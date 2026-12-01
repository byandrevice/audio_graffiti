package com.scanner.audio_graffiti;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.scanner.audio_graffiti.repository.BlockRepository;
import com.scanner.audio_graffiti.ui.ThemeUtils;

import java.io.File;

/**
 * User Profile Page (activity_user_profile.xml).
 * Displays another student's profile info, email handle, posted campus voice drops, and a button to block/unblock them.
 */
public class UserProfileActivity extends AppCompatActivity {

    private ImageView userAvatar;
    private TextView userDisplayName;
    private TextView userEmailHandle;
    private TextView userBio;
    private Button btnBlockUser;

    private String targetUsername = "@campusknight";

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

            if (!TextUtils.isEmpty(intentUser)) {
                targetUsername = intentUser.startsWith("@") ? intentUser : "@" + intentUser;
                if (userDisplayName != null) userDisplayName.setText(intentUser);
            }

            if (!TextUtils.isEmpty(intentEmail) && userEmailHandle != null) {
                userEmailHandle.setText(intentEmail);
            }
        }

        // Load custom profile avatar photo if available
        loadUserAvatar();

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

    private void loadUserAvatar() {
        if (userAvatar == null) return;
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        String uid = (currentUser != null && currentUser.getUid() != null) ? currentUser.getUid() : "user";
        SharedPreferences prefs = getSharedPreferences("profile_prefs", MODE_PRIVATE);
        String localAvatarPath = prefs.getString("saved_avatar_path_" + uid, null);

        if (!TextUtils.isEmpty(localAvatarPath)) {
            File avatarFile = new File(localAvatarPath);
            if (avatarFile.exists()) {
                Glide.with(this)
                        .load(avatarFile)
                        .circleCrop()
                        .into(userAvatar);
            }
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
