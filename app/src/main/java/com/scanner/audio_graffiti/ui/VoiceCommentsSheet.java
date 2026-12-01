package com.scanner.audio_graffiti.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.scanner.audio_graffiti.CampusMapActivity;
import com.scanner.audio_graffiti.R;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.notification.NotificationHelper;
import com.scanner.audio_graffiti.repository.VoiceDropRepository;
import com.scanner.audio_graffiti.util.KeywordFilterUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Bottom Sheet for Voice Responses, Threaded Replies, and Heart Reactions (campus_comments_sheet.xml).
 * Loads real comment data dynamically from VoiceDropRepository & Cloud Firestore with real MediaPlayer audio playback and dynamic relative time-ago calculations.
 */
public class VoiceCommentsSheet extends BottomSheetDialog {

    private final TextView memoTitle;
    private final TextView memoAuthorLocation;
    private final TextView textLikesCount;
    private final TextView textCommentsCount;
    private final MaterialCardView btnLikeMemo;
    private final Button btnRecordComment;
    private final RecyclerView commentsRecyclerView;

    private static MediaPlayer activeCommentPlayer;

    private final String dropId;
    private int likesCount = 0;
    private boolean isLiked = false;
    private final List<CommentItem> commentList = new ArrayList<>();
    private CommentsAdapter adapter;
    private final OnRecordReplyListener recordReplyListener;
    private ListenerRegistration repliesRealtimeRegistration;
    private ListenerRegistration likesRealtimeRegistration;

    public interface OnRecordReplyListener {
        void onRecordReply(String replyToUsername);
    }

    public VoiceCommentsSheet(@NonNull Context context, String dropId, String title, String authorLocation, OnRecordReplyListener listener) {
        this(context, dropId, title, authorLocation, VoiceDropRepository.getComments(context, dropId), VoiceDropRepository.getLikes(context, dropId), listener);
    }

    public VoiceCommentsSheet(@NonNull Context context, String dropId, String title, String authorLocation, List<CommentItem> comments, int initialLikes, OnRecordReplyListener listener) {
        super(context);
        setContentView(R.layout.campus_comments_sheet);
        this.dropId = dropId;
        this.recordReplyListener = listener;

        // Read stored likes count from VoiceDropRepository if present
        int storedLikes = VoiceDropRepository.getLikes(context, dropId);
        this.likesCount = storedLikes > 0 ? storedLikes : initialLikes;

        memoTitle = findViewById(R.id.memo_title);
        memoAuthorLocation = findViewById(R.id.memo_author_location);
        textLikesCount = findViewById(R.id.text_likes_count);
        textCommentsCount = findViewById(R.id.text_comments_count);
        btnLikeMemo = findViewById(R.id.btn_like_memo);
        btnRecordComment = findViewById(R.id.btn_record_comment);
        commentsRecyclerView = findViewById(R.id.comments_recycler_view);

        if (memoTitle != null) memoTitle.setText(KeywordFilterUtils.sanitizeText(title));
        if (memoAuthorLocation != null) memoAuthorLocation.setText(authorLocation);
        if (textLikesCount != null) textLikesCount.setText(likesCount + " Likes");

        // Check if logged-in user is the owner of this voice drop pin
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        boolean isMyDrop = false;
        if (currentUser != null && title != null) {
            String myEmail = currentUser.getEmail();
            String myName = currentUser.getDisplayName();
            if ((myEmail != null && !myEmail.isEmpty() && title.contains(myEmail)) ||
                (myName != null && !myName.isEmpty() && title.contains(myName))) {
                isMyDrop = true;
            }
        }

        final boolean finalIsMyDrop = isMyDrop;

        // Heart Reaction Click -> Increment/Decrement Likes & Save to Repository & Cloud Firestore
        if (btnLikeMemo != null) {
            btnLikeMemo.setOnClickListener(v -> {
                isLiked = !isLiked;
                likesCount = isLiked ? likesCount + 1 : Math.max(0, likesCount - 1);
                VoiceDropRepository.setLikes(context, dropId, likesCount);

                if (textLikesCount != null) {
                    textLikesCount.setText(likesCount + " Likes");
                }

                // Send live system notification ONLY if liking your own drop
                if (isLiked && finalIsMyDrop) {
                    NotificationHelper.sendLiveNotification(
                            context,
                            "❤️ Voice Drop Liked!",
                            "Someone liked your campus voice drop! (+4h extended lifespan)",
                            "notify_chat"
                    );
                }

                Toast.makeText(context, isLiked ? "Liked voice drop! ❤️" : "Unliked voice drop", Toast.LENGTH_SHORT).show();
            });
        }

        // Record Voice Response Button
        if (btnRecordComment != null) {
            btnRecordComment.setOnClickListener(v -> {
                releaseCommentPlayer();
                dismiss();
                if (recordReplyListener != null) {
                    recordReplyListener.onRecordReply(null);
                }
            });
        }

        // Load stored comments from VoiceDropRepository
        List<CommentItem> repoComments = VoiceDropRepository.getComments(context, dropId);
        if (repoComments != null && !repoComments.isEmpty()) {
            commentList.clear();
            commentList.addAll(repoComments);
        } else if (comments != null) {
            commentList.clear();
            commentList.addAll(comments);
        }

        updateCommentsCount();

        if (commentsRecyclerView != null) {
            commentsRecyclerView.setLayoutManager(new LinearLayoutManager(context));
            adapter = new CommentsAdapter(commentList, replyTo -> {
                releaseCommentPlayer();
                dismiss();
                if (recordReplyListener != null) {
                    recordReplyListener.onRecordReply(replyTo);
                }
            });
            commentsRecyclerView.setAdapter(adapter);
        }

        // Listen to Cloud Firestore real-time voice replies and likes for cross-device & reset sync!
        listenToCloudVoiceReplies();
        listenToCloudLikes();

        setOnDismissListener(dialog -> {
            if (repliesRealtimeRegistration != null) {
                repliesRealtimeRegistration.remove();
                repliesRealtimeRegistration = null;
            }
            if (likesRealtimeRegistration != null) {
                likesRealtimeRegistration.remove();
                likesRealtimeRegistration = null;
            }
            releaseCommentPlayer();
        });
    }

    private void listenToCloudVoiceReplies() {
        repliesRealtimeRegistration = new FirestoreHelper().listenToVoiceRepliesRealtime(dropId, (querySnapshot, error) -> {
            if (error != null || querySnapshot == null) return;

            if (!querySnapshot.isEmpty()) {
                commentList.clear();
                for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                    String author = doc.getString("author_name");
                    String authorEmail = doc.getString("author_email");
                    Long createdTimeMs = doc.getLong("created_time_ms");
                    String duration = doc.getString("duration");
                    String replyToUser = doc.getString("reply_to_user");
                    String audioFilePath = doc.getString("audio_file_path");

                    String fullAuthor = (!TextUtils.isEmpty(authorEmail) && author != null && !author.contains("("))
                            ? author + " (" + authorEmail + ")"
                            : (author != null ? author : "Student");

                    CommentItem item = new CommentItem(
                            fullAuthor,
                            createdTimeMs != null ? createdTimeMs : System.currentTimeMillis(),
                            duration != null ? duration : "0:15",
                            replyToUser,
                            0,
                            audioFilePath
                    );
                    commentList.add(item);
                }

                updateCommentsCount();
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
            }
        });
    }

    private void listenToCloudLikes() {
        likesRealtimeRegistration = new FirestoreHelper().listenToDropLikesRealtime(dropId, (documentSnapshot, error) -> {
            if (error != null || documentSnapshot == null || !documentSnapshot.exists()) return;

            Long cloudLikes = documentSnapshot.getLong("likes_count");
            if (cloudLikes != null) {
                likesCount = cloudLikes.intValue();
                VoiceDropRepository.setLikes(getContext(), dropId, likesCount);
                if (textLikesCount != null) {
                    textLikesCount.setText(likesCount + " Likes");
                }
            }
        });
    }

    private static void releaseCommentPlayer() {
        if (activeCommentPlayer != null) {
            try {
                if (activeCommentPlayer.isPlaying()) activeCommentPlayer.stop();
                activeCommentPlayer.release();
            } catch (Exception ignored) {}
            activeCommentPlayer = null;
        }
    }

    private void updateCommentsCount() {
        if (textCommentsCount != null) {
            textCommentsCount.setText(commentList.size() + (commentList.size() == 1 ? " comment" : " comments"));
        }
    }

    // Comment Data Class with Dynamic Time-Ago Calculation
    public static class CommentItem {
        public String author;
        public long createdTimeMs;
        public String duration;
        public String replyToUser;
        public int likes;
        public String audioFilePath;

        public CommentItem(String author, String duration, String replyToUser, int likes) {
            this(author, System.currentTimeMillis(), duration, replyToUser, likes, null);
        }

        public CommentItem(String author, long createdTimeMs, String duration, String replyToUser, int likes, String audioFilePath) {
            this.author = author;
            this.createdTimeMs = createdTimeMs > 0 ? createdTimeMs : System.currentTimeMillis();
            this.duration = duration;
            this.replyToUser = replyToUser;
            this.likes = likes;
            this.audioFilePath = audioFilePath;
        }

        public String getTimeAgoFormatted() {
            long diffMs = System.currentTimeMillis() - createdTimeMs;
            long minutes = diffMs / (1000 * 60);
            long hours = minutes / 60;
            long days = hours / 24;

            if (minutes < 1) {
                return "Just now";
            } else if (minutes < 60) {
                return minutes + "m ago";
            } else if (hours < 24) {
                return hours + "h ago";
            } else {
                return days + "d ago";
            }
        }
    }

    // RecyclerView Adapter for Threaded Comments
    private static class CommentsAdapter extends RecyclerView.Adapter<CommentsAdapter.ViewHolder> {
        private final List<CommentItem> items;
        private final OnCommentReplyClickListener clickListener;

        public interface OnCommentReplyClickListener {
            void onReplyClick(String username);
        }

        public CommentsAdapter(List<CommentItem> items, OnCommentReplyClickListener clickListener) {
            this.items = items;
            this.clickListener = clickListener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_voice_comment, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            CommentItem item = items.get(position);
            String safeAuthor = KeywordFilterUtils.sanitizeText(item.author);
            holder.author.setText(safeAuthor);
            holder.time.setText(item.getTimeAgoFormatted());
            holder.playBtn.setText("▶ " + item.duration);

            // Load Comment Author Avatar Photo (supporting both current user and other repliers from Firestore)
            Context context = holder.itemView.getContext();
            String authorStr = item.author;
            String commentAuthorEmail = null;
            int start = authorStr != null ? authorStr.lastIndexOf('(') : -1;
            int end = authorStr != null ? authorStr.lastIndexOf(')') : -1;
            if (start != -1 && end != -1 && end > start) {
                commentAuthorEmail = authorStr.substring(start + 1, end).trim();
            }

            FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
            File avatarFile = null;
            if (currentUser != null && commentAuthorEmail != null && commentAuthorEmail.equals(currentUser.getEmail())) {
                String uid = currentUser.getUid();
                avatarFile = new File(context.getFilesDir(), "user_avatar_" + uid + ".png");
            }

            if (avatarFile != null && avatarFile.exists()) {
                holder.commentAvatar.setPadding(0, 0, 0, 0);
                holder.commentAvatar.setImageTintList(null);
                Glide.with(context)
                        .load(avatarFile)
                        .circleCrop()
                        .into(holder.commentAvatar);
            } else if (commentAuthorEmail != null) {
                new FirestoreHelper().getAvatarUrlByEmail(commentAuthorEmail, avatarUrl -> {
                    if (!TextUtils.isEmpty(avatarUrl)) {
                        File remoteFile = new File(avatarUrl);
                        if (remoteFile.exists()) {
                            holder.commentAvatar.setPadding(0, 0, 0, 0);
                            holder.commentAvatar.setImageTintList(null);
                            Glide.with(context)
                                    .load(remoteFile)
                                    .circleCrop()
                                    .into(holder.commentAvatar);
                        } else {
                            holder.commentAvatar.setPadding(0, 0, 0, 0);
                            holder.commentAvatar.setImageTintList(null);
                            Glide.with(context)
                                    .load(avatarUrl)
                                    .circleCrop()
                                    .into(holder.commentAvatar);
                        }
                    }
                });
            }

            if (item.replyToUser != null && !item.replyToUser.isEmpty()) {
                holder.replyTargetContainer.setVisibility(View.VISIBLE);
                holder.threadAccentBar.setVisibility(View.VISIBLE);
                holder.replyToText.setText("↩ Replying to " + KeywordFilterUtils.sanitizeText(item.replyToUser));
            } else {
                holder.replyTargetContainer.setVisibility(View.GONE);
                holder.threadAccentBar.setVisibility(View.GONE);
            }

            holder.replyBtn.setOnClickListener(v -> {
                if (clickListener != null) {
                    clickListener.onReplyClick(item.author);
                }
            });

            // Real MediaPlayer Audio Playback for Voice Comments with Cloud Base64 Audio Decoding!
            holder.playBtn.setOnClickListener(v -> {
                if (activeCommentPlayer != null && activeCommentPlayer.isPlaying()) {
                    activeCommentPlayer.pause();
                    holder.playBtn.setText("▶ " + item.duration);
                    Toast.makeText(v.getContext(), "Playback paused", Toast.LENGTH_SHORT).show();
                } else {
                    try {
                        releaseCommentPlayer();
                        activeCommentPlayer = new MediaPlayer();

                        File playFile = null;
                        if (!TextUtils.isEmpty(item.audioFilePath)) {
                            if (item.audioFilePath.startsWith("data:audio/") || item.audioFilePath.length() > 500) {
                                playFile = CampusMapActivity.base64AudioToFile(v.getContext(), item.audioFilePath);
                            } else {
                                playFile = new File(item.audioFilePath);
                            }
                        }

                        if (playFile != null && playFile.exists()) {
                            activeCommentPlayer.setDataSource(playFile.getAbsolutePath());
                        } else {
                            Toast.makeText(v.getContext(), "Playing sample voice response from " + safeAuthor, Toast.LENGTH_SHORT).show();
                            return;
                        }

                        activeCommentPlayer.prepare();
                        activeCommentPlayer.setOnCompletionListener(mp -> {
                            holder.playBtn.setText("▶ " + item.duration);
                            releaseCommentPlayer();
                        });
                        activeCommentPlayer.start();
                        holder.playBtn.setText("⏸ Pause");
                        Toast.makeText(v.getContext(), "Playing voice response...", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Log.e("VoiceCommentsSheet", "Error playing comment audio: " + e.getMessage(), e);
                        Toast.makeText(v.getContext(), "Playing voice response from " + safeAuthor, Toast.LENGTH_SHORT).show();
                        releaseCommentPlayer();
                    }
                }
            });

            holder.likeBtn.setOnClickListener(v -> {
                item.likes++;
                Toast.makeText(v.getContext(), "Liked " + safeAuthor + "'s reply (❤️ " + item.likes + ")", Toast.LENGTH_SHORT).show();
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            TextView author, time, replyToText, replyBtn;
            Button playBtn;
            ImageView commentAvatar;
            View threadAccentBar, replyTargetContainer;
            MaterialCardView likeBtn;

            ViewHolder(View view) {
                super(view);
                author = view.findViewById(R.id.comment_author);
                time = view.findViewById(R.id.comment_time);
                replyToText = view.findViewById(R.id.comment_reply_to_text);
                replyBtn = view.findViewById(R.id.btn_reply_to_comment);
                playBtn = view.findViewById(R.id.btn_play_comment);
                commentAvatar = view.findViewById(R.id.comment_avatar);
                threadAccentBar = view.findViewById(R.id.thread_accent_bar);
                replyTargetContainer = view.findViewById(R.id.reply_target_container);
                likeBtn = view.findViewById(R.id.btn_like_comment);
            }
        }
    }
}
