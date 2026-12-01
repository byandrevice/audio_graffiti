package com.scanner.audio_graffiti.firebase;

import android.util.Log;
import android.content.Context;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.EventListener;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.QuerySnapshot;
import com.scanner.audio_graffiti.database.entity.User;
import com.scanner.audio_graffiti.CampusMapActivity;
import com.scanner.audio_graffiti.database.entity.VoiceMemo;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.HashMap;
import java.util.Map;

public class FirestoreHelper {

    private static final String TAG = "FirestoreHelper";
    private static final int MAX_AUDIO_BYTES = 700_000;
    private static final ExecutorService FILE_IO = Executors.newSingleThreadExecutor();
    private final FirebaseFirestore firestore;

    public FirestoreHelper() {
        this(FirebaseFirestore.getInstance());
    }

    public FirestoreHelper(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    // Save or update User in Firestore 'users' collection using UID
    public Task<Void> saveUserToFirestoreWithUid(String uid, User user) {
        Map<String, Object> userData = new HashMap<>();
        userData.put("uid", uid);
        userData.put("user_name", user.getUserName());
        userData.put("email", user.getEmail());
        userData.put("avatar_url", user.getAvatarUrl());
        userData.put("is_banned", user.isBanned());
        userData.put("is_annonymous", user.isAnonymous());
        userData.put("create_at", user.getCreateAt());

        String docId = (uid != null && !uid.isEmpty()) ? uid : String.valueOf(user.getUserId());

        return firestore.collection("users")
                .document(docId)
                .set(userData)
                .addOnFailureListener(e -> Log.e(TAG, "saveUserToFirestoreWithUid error: " + e.getMessage()));
    }

    // Save or update User in Firestore 'users' collection
    public void saveUserToFirestore(User user) {
        Map<String, Object> userData = new HashMap<>();
        userData.put("user_id", user.getUserId());
        userData.put("user_name", user.getUserName());
        userData.put("fname", user.getFname());
        userData.put("lname", user.getLname());
        userData.put("email", user.getEmail());
        userData.put("avatar_url", user.getAvatarUrl());
        userData.put("is_banned", user.isBanned());
        userData.put("is_annonymous", user.isAnonymous());
        userData.put("create_at", user.getCreateAt());

        firestore.collection("users")
                .document(String.valueOf(user.getUserId()))
                .set(userData)
                .addOnFailureListener(e -> Log.e(TAG, "saveUserToFirestore error: " + e.getMessage()));
    }

    // Fetch user document from Firestore 'users' collection
    public void getUserFromFirestore(String uid, OnSuccessListener<DocumentSnapshot> listener) {
        if (uid == null || uid.isEmpty()) return;
        firestore.collection("users").document(uid).get()
                .addOnSuccessListener(listener)
                .addOnFailureListener(e -> Log.e(TAG, "getUserFromFirestore error: " + e.getMessage()));
    }

    // Update user profile fields in Firestore
    public void updateUserInFirestore(String uid, String userName, String email) {
        if (uid == null || uid.isEmpty()) return;
        Map<String, Object> updates = new HashMap<>();
        updates.put("user_name", userName);
        updates.put("email", email);

        firestore.collection("users").document(uid).update(updates)
                .addOnFailureListener(e -> Log.e(TAG, "updateUserInFirestore error: " + e.getMessage()));
    }

    // Update user avatar URL in Firestore
    public void updateAvatarUrlInFirestore(String uid, String avatarUrl) {
        if (uid == null || uid.isEmpty()) return;
        Map<String, Object> updates = new HashMap<>();
        updates.put("avatar_url", avatarUrl);

        firestore.collection("users").document(uid).update(updates)
                .addOnFailureListener(e -> Log.e(TAG, "updateAvatarUrlInFirestore error: " + e.getMessage()));
    }

    // Fetch user avatar URL by email from Firestore 'users' collection
    public void getAvatarUrlByEmail(String email, OnSuccessListener<String> listener) {
        if (email == null || email.isEmpty()) return;
        firestore.collection("users")
                .whereEqualTo("email", email)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        String avatarUrl = doc.getString("avatar_url");
                        if (avatarUrl != null && !avatarUrl.isEmpty()) {
                            listener.onSuccess(avatarUrl);
                            return;
                        }
                    }
                })
                .addOnFailureListener(e -> Log.e(TAG, "getAvatarUrlByEmail error: " + e.getMessage()));
    }

    // Delete user from Firestore
    public void deleteUserFromFirestore(String uid) {
        if (uid == null || uid.isEmpty()) return;
        firestore.collection("users").document(uid).delete()
                .addOnFailureListener(e -> Log.e(TAG, "deleteUserFromFirestore error: " + e.getMessage()));
    }

    /** Preserve Bao's Base64 audio contract; acknowledge one bounded, retry-safe Firestore save. */
    public Task<DocumentReference> publishVoiceMemo(File audio, VoiceMemo memo, String ownerUid) {
        if (ownerUid == null || ownerUid.isEmpty()) return Tasks.forException(new IllegalArgumentException("Please sign in before posting."));
        if (audio == null || !audio.isFile()) return Tasks.forException(new IOException("The recording is no longer available."));
        DocumentReference post = firestore.collection("voice_memos").document(ownerUid + "-" + audio.getName());
        return Tasks.call(FILE_IO, () -> {
            long size = audio.length();
            // Base64 expands by 4/3; leave room for metadata below Firestore's 1 MiB limit.
            if (size == 0 || size > MAX_AUDIO_BYTES) throw new IOException("Recording is empty or too large. Please record again (60 seconds maximum).");
            String encoded = CampusMapActivity.fileToBase64Audio(audio);
            if (encoded.isEmpty()) throw new IOException("Recording could not be read. Your draft is still available.");
            return encoded;
        }).onSuccessTask(encoded -> {
            memo.setAudioFileUrl(encoded);
            return post.set(voiceMemoData(memo, ownerUid)).continueWith(task -> {
                if (!task.isSuccessful()) throw task.getException();
                return post;
            });
        });
    }

    /** Delete the selected memo and its embedded audio after checking the current owner. */
    public Task<Void> deleteOwnVoiceMemo(String postId, String uid, String email) {
        if (postId == null || postId.isEmpty() || uid == null || uid.isEmpty())
            return Tasks.forException(new IllegalArgumentException("Please sign in to delete your voice drop."));
        DocumentReference post = firestore.collection("voice_memos").document(postId);
        return firestore.<Void>runTransaction(transaction -> {
            com.google.firebase.firestore.DocumentSnapshot doc = transaction.get(post);
            if (!doc.exists()) return null;
            String owner = doc.getString("owner_uid");
            boolean owns = owner != null && !owner.isEmpty() ? uid.equals(owner)
                    : email != null && email.equalsIgnoreCase(doc.getString("author_email"));
            if (!owns) throw new IllegalStateException("You can only delete your own voice drops.");
            transaction.delete(post);
            return null;
        });
    }

    private Map<String, Object> voiceMemoData(VoiceMemo memo, String ownerUid) {
        Map<String, Object> memoData = new HashMap<>();
        memoData.put("owner_uid", ownerUid);
        memoData.put("pin_id", memo.getUserId());
        memoData.put("latitude", memo.getLatitude());
        memoData.put("longitude", memo.getLongitude());
        memoData.put("location_name", memo.getLocationName());
        memoData.put("audio_file_url", memo.getAudioFileUrl());
        memoData.put("duration_seconds", memo.getDurationSeconds());
        memoData.put("status", memo.getStatus());
        memoData.put("author_name", memo.getAuthorName());
        memoData.put("author_email", memo.getAuthorEmail());
        memoData.put("create_at", memo.getCreateAt());

        return memoData;
    }

    /** Decode Bao's shared audio format off the UI thread, retaining legacy local playback. */
    public Task<File> getVoiceMemoAudio(Context context, String source) {
        if (source != null && (source.startsWith("data:audio/") || source.length() > 500)) {
            return Tasks.call(FILE_IO, () -> {
                File decoded = CampusMapActivity.base64AudioToFile(context, source);
                if (decoded == null || decoded.length() == 0) throw new IOException("The shared recording could not be read.");
                return decoded;
            });
        }
        File local = source != null ? new File(source) : null;
        return local != null && local.isFile() ? Tasks.forResult(local)
                : Tasks.forException(new IOException("This recording is unavailable on this device."));
    }

    // Fetch all saved voice memos from Firestore 'voice_memos' collection
    public void getAllVoiceMemosFromFirestore(OnSuccessListener<QuerySnapshot> listener) {
        firestore.collection("voice_memos").get()
                .addOnSuccessListener(listener)
                .addOnFailureListener(e -> Log.e(TAG, "getAllVoiceMemosFromFirestore error: " + e.getMessage()));
    }

    // Real-Time Firebase Listener for voice_memos collection
    public ListenerRegistration listenToVoiceMemosRealtime(EventListener<QuerySnapshot> listener) {
        return firestore.collection("voice_memos")
                .addSnapshotListener(MetadataChanges.INCLUDE, listener);
    }

    // Save Voice Reply / Comment to Cloud Firestore 'voice_replies' collection
    public void saveVoiceReplyToFirestore(String parentDropId, String authorName, String authorEmail, String duration, String replyToUser, String audioFilePath) {
        Map<String, Object> replyData = new HashMap<>();
        replyData.put("parent_drop_id", parentDropId);
        replyData.put("author_name", authorName);
        replyData.put("author_email", authorEmail != null ? authorEmail : "student@ucf.edu");
        replyData.put("duration", duration);
        replyData.put("reply_to_user", replyToUser);
        replyData.put("audio_file_path", audioFilePath != null ? audioFilePath : "");
        replyData.put("created_time_ms", System.currentTimeMillis());

        firestore.collection("voice_replies")
                .add(replyData)
                .addOnFailureListener(e -> Log.e(TAG, "saveVoiceReplyToFirestore error: " + e.getMessage()));
    }

    // Real-Time Firebase Listener for voice replies on a specific voice drop pin
    public ListenerRegistration listenToVoiceRepliesRealtime(String parentDropId, EventListener<QuerySnapshot> listener) {
        return firestore.collection("voice_replies")
                .whereEqualTo("parent_drop_id", parentDropId)
                .addSnapshotListener(listener);
    }

    // Save or Update Likes in Cloud Firestore 'voice_likes' collection
    public void updateDropLikesInFirestore(String dropId, int likesCount) {
        if (dropId == null || dropId.isEmpty()) return;
        Map<String, Object> likesData = new HashMap<>();
        likesData.put("drop_id", dropId);
        likesData.put("likes_count", Math.max(0, likesCount));

        firestore.collection("voice_likes")
                .document(dropId)
                .set(likesData)
                .addOnFailureListener(e -> Log.e(TAG, "updateDropLikesInFirestore error: " + e.getMessage()));
    }

    // Real-Time Firebase Listener for likes on a specific voice drop pin
    public ListenerRegistration listenToDropLikesRealtime(String dropId, EventListener<DocumentSnapshot> listener) {
        return firestore.collection("voice_likes")
                .document(dropId)
                .addSnapshotListener(listener);
    }

    // Save User/Pin Report to Firestore 'reports' collection
    public void saveReportToFirestore(String reporterUid, String reportedUser, String postId, String reason, String details) {
        Map<String, Object> reportData = new HashMap<>();
        reportData.put("reporter_uid", reporterUid != null ? reporterUid : "anonymous");
        reportData.put("reported_user", reportedUser != null ? reportedUser : "@campusknight");
        if (postId != null && !postId.isEmpty()) reportData.put("reported_post_id", postId);
        reportData.put("reason", reason != null ? reason : "General report");
        reportData.put("details", details != null ? details : "");
        reportData.put("status", "PENDING_REVIEW");
        reportData.put("create_at", String.valueOf(System.currentTimeMillis()));

        firestore.collection("reports")
                .add(reportData)
                .addOnFailureListener(e -> Log.e(TAG, "saveReportToFirestore error: " + e.getMessage()));
    }
}
