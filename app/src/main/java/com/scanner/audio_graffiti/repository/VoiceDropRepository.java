package com.scanner.audio_graffiti.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.ui.VoiceCommentsSheet.CommentItem;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Repository to persist voice drop likes, reactions, voice comments, and gamified expiration timers in SharedPreferences & Cloud Firestore across app sessions and devices.
 * Default lifespan: 24 Hours. Adds +4 Hours for every 10 Likes.
 */
public class VoiceDropRepository {

    private static final String TAG = "VoiceDropRepository";
    private static final String PREFS_NAME = "voice_drop_repository_prefs";
    private static final String KEY_LIKES_PREFIX = "likes_";
    private static final String KEY_COMMENTS_PREFIX = "comments_";
    private static final String KEY_CREATED_PREFIX = "created_";

    private static final Map<String, Integer> dropLikesMap = new HashMap<>();
    private static final Map<String, List<CommentItem>> dropCommentsMap = new HashMap<>();

    public static int getLikes(Context context, String dropId) {
        if (dropId == null) return 0;
        if (dropLikesMap.containsKey(dropId) && dropLikesMap.get(dropId) != null) {
            return dropLikesMap.get(dropId);
        }
        if (context != null) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            int savedLikes = prefs.getInt(KEY_LIKES_PREFIX + dropId, 0);
            dropLikesMap.put(dropId, savedLikes);
            return savedLikes;
        }
        return 0;
    }

    public static void setLikes(Context context, String dropId, int likes) {
        if (dropId == null) return;
        int validLikes = Math.max(0, likes);
        dropLikesMap.put(dropId, validLikes);

        if (context != null) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putInt(KEY_LIKES_PREFIX + dropId, validLikes).apply();
        }

        // Sync Likes Count to Cloud Firestore 'voice_likes' collection!
        try {
            new FirestoreHelper().updateDropLikesInFirestore(dropId, validLikes);
        } catch (Exception e) {
            Log.e(TAG, "Error syncing likes to Cloud Firestore", e);
        }
    }

    public static List<CommentItem> getComments(Context context, String dropId) {
        if (dropId == null) return new ArrayList<>();
        if (dropCommentsMap.containsKey(dropId) && dropCommentsMap.get(dropId) != null) {
            return dropCommentsMap.get(dropId);
        }
        if (context != null) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String json = prefs.getString(KEY_COMMENTS_PREFIX + dropId, null);
            if (json != null) {
                try {
                    List<CommentItem> savedList = new ArrayList<>();
                    JSONArray array = new JSONArray(json);
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject obj = array.getJSONObject(i);
                        String author = obj.optString("author", "Student");
                        long createdTimeMs = obj.optLong("createdTimeMs", System.currentTimeMillis());
                        String duration = obj.optString("duration", "0:15");
                        String replyToUser = obj.has("replyToUser") ? obj.optString("replyToUser", null) : null;
                        int likes = obj.optInt("likes", 0);
                        String audioFilePath = obj.has("audioFilePath") ? obj.optString("audioFilePath", null) : null;

                        savedList.add(new CommentItem(author, createdTimeMs, duration, replyToUser, likes, audioFilePath));
                    }
                    dropCommentsMap.put(dropId, savedList);
                    return savedList;
                } catch (Exception e) {
                    Log.e(TAG, "Error deserializing comments JSON", e);
                }
            }
        }
        List<CommentItem> newList = new ArrayList<>();
        dropCommentsMap.put(dropId, newList);
        return newList;
    }

    public static void addComment(Context context, String dropId, CommentItem comment) {
        if (dropId == null || comment == null) return;
        List<CommentItem> list = getComments(context, dropId);
        list.add(comment);
        dropCommentsMap.put(dropId, list);

        if (context != null) {
            try {
                JSONArray array = new JSONArray();
                for (CommentItem item : list) {
                    JSONObject obj = new JSONObject();
                    obj.put("author", item.author);
                    obj.put("createdTimeMs", item.createdTimeMs);
                    obj.put("duration", item.duration);
                    if (item.replyToUser != null) obj.put("replyToUser", item.replyToUser);
                    obj.put("likes", item.likes);
                    if (item.audioFilePath != null) obj.put("audioFilePath", item.audioFilePath);
                    array.put(obj);
                }
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit().putString(KEY_COMMENTS_PREFIX + dropId, array.toString()).apply();
            } catch (Exception e) {
                Log.e(TAG, "Error serializing comments JSON", e);
            }
        }

        // Save Voice Reply to Cloud Firestore for Cross-Device & PC Sync!
        try {
            FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
            String authorEmail = currentUser != null ? currentUser.getEmail() : "student@ucf.edu";
            new FirestoreHelper().saveVoiceReplyToFirestore(
                    dropId,
                    comment.author,
                    authorEmail,
                    comment.duration,
                    comment.replyToUser,
                    comment.audioFilePath
            );
        } catch (Exception e) {
            Log.e(TAG, "Error saving reply to Cloud Firestore", e);
        }
    }

    // Expiration Timer & Gamified Extended Lifespan (+4 Hours per 10 Likes)
    public static long getCreatedTimeMs(Context context, String dropId) {
        if (context == null || dropId == null) return System.currentTimeMillis();
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long time = prefs.getLong(KEY_CREATED_PREFIX + dropId, 0L);
        if (time == 0L) {
            // Initialize sample/yesterday pins to 14 hours ago so they actively count down (~10h left)
            time = System.currentTimeMillis() - (14 * 3600000L);
            prefs.edit().putLong(KEY_CREATED_PREFIX + dropId, time).apply();
        }
        return time;
    }

    public static long getRemainingHours(Context context, String dropId) {
        long createdTime = getCreatedTimeMs(context, dropId);
        int likes = getLikes(context, dropId);

        int bonusHours = (likes / 10) * 4;
        int totalLifespanHours = 24 + bonusHours;

        long expirationTimeMs = createdTime + (totalLifespanHours * 3600000L);
        long remainingMs = expirationTimeMs - System.currentTimeMillis();

        return Math.max(0, remainingMs / 3600000L);
    }

    public static boolean isDropExpired(Context context, String dropId) {
        long createdTime = getCreatedTimeMs(context, dropId);
        int likes = getLikes(context, dropId);

        int bonusHours = (likes / 10) * 4;
        int totalLifespanHours = 24 + bonusHours;

        long expirationTimeMs = createdTime + (totalLifespanHours * 3600000L);
        return System.currentTimeMillis() > expirationTimeMs;
    }
}
