package com.scanner.audio_graffiti;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.repository.BlockRepository;
import com.scanner.audio_graffiti.ui.ThemeUtils;

import java.io.File;

/**
 * User Profile Page (activity_user_profile.xml).
 * Displays another student's clean profile info, email handle, posted campus voice drops, and a button to block/unblock them.
 */
public class UserProfileActivity extends AppCompatActivity {

    private ImageView userAvatar;
    private TextView userDisplayName;
    private TextView userEmailHandle;
    private TextView userBio;
    private Button btnBlockUser;

    private String targetUsername = "Student";
    private String targetEmail = "student@ucf.edu";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_user_profile);

        ThemeUtils.applyTheme(this);

        userAvatar = findViewById(R.id.user_avatar);
        userDisplayName = findViewById(R.id.user_display_name);
        userEmailHandle = findViewById(R.id.user_email_handle);
        userBio = findViewById(R.id.user_bio);
        btnBlockUser = findViewById(R.id.btn_block_user);

        // Circular Back Button -> Returns to previous screen
        View backButton = findViewById(R.id.back_button_card);
        if (backButton != null) {
            backButton.setOnClickListener(v -> finish());
        }

        // Read Intent Extras passed from map pin or comment author click
        if (getIntent() != null) {
            String intentUser = getIntent().getStringExtra("user_name");
            String intentEmail = getIntent().getStringExtra("user_email");

            parseStudentInfo(intentUser, intentEmail);
        }

        // Load custom profile avatar photo from Cloud Firestore or local storage
        loadUserAvatar(targetEmail);

        // Update Block / Unblock Button State
        updateBlockButtonUI();

        // Block / Unblock Button Click Listener
        if (btnBlockUser != null) {
            btnBlockUser.setOnClickListener(v -> {
                boolean isBlocked = BlockRepository.isUserBlocked(this, targetUsername);
                if (isBlocked) {
                    BlockRepository.unblockUser(this, targetUsername);
                    Toast.makeText(this, "Unblocked " + targetUsername, Toast.LENGTH_SHORT).show();
                } else {
                    BlockRepository.blockUser(this, targetUsername);
                    Toast.makeText(this, "🚫 Blocked " + targetUsername + ". Their voice drops are now hidden from your map.", Toast.LENGTH_LONG).show();
                }
                updateBlockButtonUI();
            });
        }

        // Sample Voice Posts Play Buttons
        View btnPlay1 = findViewById(R.id.btn_play_post_1);
        View btnPlay2 = findViewById(R.id.btn_play_post_2);

        if (btnPlay1 != null) {
            btnPlay1.setOnClickListener(v -> Toast.makeText(this, "Playing voice drop near Student Union...", Toast.LENGTH_SHORT).show());
        }
        if (btnPlay2 != null) {
            btnPlay2.setOnClickListener(v -> Toast.makeText(this, "Playing study drop near Hitt Library...", Toast.LENGTH_SHORT).show());
        }
    }

    private void parseStudentInfo(String rawTitle, String rawEmail) {
        if (TextUtils.isEmpty(rawTitle)) return;

        String cleanName = rawTitle;
        String cleanEmail = rawEmail;

        // Strip "Drop by " prefix if present
        if (cleanName.startsWith("Drop by ")) {
            cleanName = cleanName.substring("Drop by ".length()).trim();
        }

        // Extract email inside parentheses if present e.g. "Bias (bias@ucf.edu)"
        int start = cleanName.lastIndexOf('(');
        int end = cleanName.lastIndexOf(')');
        if (start != -1 && end != -1 && end > start) {
            cleanEmail = cleanName.substring(start + 1, end).trim();
            cleanName = cleanName.substring(0, start).trim();
        }

        targetUsername = cleanName;
        targetEmail = !TextUtils.isEmpty(cleanEmail) ? cleanEmail : cleanName.toLowerCase().replace(" ", "") + "@ucf.edu";

        if (userDisplayName != null) {
            userDisplayName.setText(cleanName);
        }

        if (userEmailHandle != null) {
            userEmailHandle.setText(targetEmail);
        }
    }

    private void loadUserAvatar(String email) {
        if (userAvatar == null) return;

        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();

        // 1. Try local file avatar if this is the current logged-in user
        if (currentUser != null && email != null && email.equalsIgnoreCase(currentUser.getEmail())) {
            String uid = currentUser.getUid();
            File avatarFile = new File(getFilesDir(), "user_avatar_" + uid + ".png");
            if (avatarFile.exists()) {
                Glide.with(this).load(avatarFile).circleCrop().into(userAvatar);
                return;
            }
        }

        // 2. Fetch avatar Base64 string or URL from Cloud Firestore
        if (!TextUtils.isEmpty(email)) {
            new FirestoreHelper().getAvatarUrlByEmail(email, avatarUrl -> {
                if (!TextUtils.isEmpty(avatarUrl)) {
                    if (avatarUrl.startsWith("data:image/")) {
                        try {
                            byte[] decodedBytes = Base64.decode(avatarUrl.substring(avatarUrl.indexOf(",") + 1), Base64.DEFAULT);
                            Glide.with(this).load(decodedBytes).circleCrop().into(userAvatar);
                        } catch (Exception ignored) {}
                    } else {
                        File remoteFile = new File(avatarUrl);
                        if (remoteFile.exists()) {
                            Glide.with(this).load(remoteFile).circleCrop().into(userAvatar);
                        } else {
                            Glide.with(this).load(avatarUrl).circleCrop().into(userAvatar);
                        }
                    }
                }
            });
        }
    }

    @SuppressWarnings("deprecation")
    private void updateBlockButtonUI() {
        if (btnBlockUser == null) return;
        boolean isBlocked = BlockRepository.isUserBlocked(this, targetUsername);
        if (isBlocked) {
            btnBlockUser.setText("UNBLOCK USER");
            btnBlockUser.setTextColor(getResources().getColor(android.R.color.darker_gray));
        } else {
            btnBlockUser.setText("BLOCK USER");
            btnBlockUser.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeUtils.applyTheme(this);
    }
}
