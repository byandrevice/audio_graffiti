package com.scanner.audio_graffiti;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.settings.SettingAccountActivity;
import com.scanner.audio_graffiti.settings.SettingHelpActivity;
import com.scanner.audio_graffiti.settings.SettingLocationActivity;
import com.scanner.audio_graffiti.settings.SettingNotificationActivity;
import com.scanner.audio_graffiti.settings.SettingPersonalizationActivity;
import com.scanner.audio_graffiti.settings.SettingPrivacyActivity;
import com.scanner.audio_graffiti.ui.ThemeUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Main Settings Hub Activity (setting_page.xml).
 * Provides quick access to Account, Personalization, Location, Notifications, Privacy, Help, and Log Out.
 */
public class SettingsActivity extends AppCompatActivity {

    private static final String TAG = "SettingsActivity";
    private static final String PROFILE_PREFS = "profile_prefs";
    private static final String KEY_LOCAL_AVATAR = "saved_avatar_path";

    private FirebaseAuth mAuth;
    private FirestoreHelper firestoreHelper;
    private ImageView avatarImageView;
    private TextView usernameTextView;
    private TextView emailTextView;

    // Gallery Photo Picker Launcher for Avatar selection
    private final ActivityResultLauncher<String> avatarPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    saveAvatarToInternalStorage(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.setting_page);

        ThemeUtils.applyTheme(this);

        mAuth = FirebaseAuth.getInstance();
        firestoreHelper = new FirestoreHelper();

        avatarImageView = findViewById(R.id.avatar_imageView);
        usernameTextView = findViewById(R.id.username_textView);
        emailTextView = findViewById(R.id.email_textView);

        loadUserData();

        // Circular Back Button -> Returns to Campus Map
        View backButton = findViewById(R.id.back_button_card);
        if (backButton != null) {
            backButton.setOnClickListener(v -> finish());
        }

        // Tapping Avatar Container -> Opens Photo Picker
        View avatarContainer = findViewById(R.id.avatar_container);
        View.OnClickListener avatarClickListener = v -> avatarPickerLauncher.launch("image/*");
        if (avatarContainer != null) avatarContainer.setOnClickListener(avatarClickListener);
        if (avatarImageView != null) avatarImageView.setOnClickListener(avatarClickListener);

        // Profile Section -> Opens Account Settings
        View profileSection = findViewById(R.id.profile_section);
        if (profileSection != null) {
            profileSection.setOnClickListener(v -> {
                Intent intent = new Intent(SettingsActivity.this, SettingAccountActivity.class);
                startActivity(intent);
            });
        }

        // Personalization Option
        View rowPersonalization = findViewById(R.id.option_personalization);
        if (rowPersonalization != null) {
            rowPersonalization.setOnClickListener(v -> {
                Intent intent = new Intent(SettingsActivity.this, SettingPersonalizationActivity.class);
                startActivity(intent);
            });
        }

        // Location Option
        View rowLocation = findViewById(R.id.option_location);
        if (rowLocation != null) {
            rowLocation.setOnClickListener(v -> {
                Intent intent = new Intent(SettingsActivity.this, SettingLocationActivity.class);
                startActivity(intent);
            });
        }

        // Notifications Option
        View rowNotifications = findViewById(R.id.option_notifications);
        if (rowNotifications != null) {
            rowNotifications.setOnClickListener(v -> {
                Intent intent = new Intent(SettingsActivity.this, SettingNotificationActivity.class);
                startActivity(intent);
            });
        }

        // Privacy Option
        View rowPrivacy = findViewById(R.id.option_privacy);
        if (rowPrivacy != null) {
            rowPrivacy.setOnClickListener(v -> {
                Intent intent = new Intent(SettingsActivity.this, SettingPrivacyActivity.class);
                startActivity(intent);
            });
        }

        // Help Option
        View rowHelp = findViewById(R.id.option_help);
        if (rowHelp != null) {
            rowHelp.setOnClickListener(v -> {
                Intent intent = new Intent(SettingsActivity.this, SettingHelpActivity.class);
                startActivity(intent);
            });
        }

        // Log Out Button -> Clears session and returns to Login
        View btnLogout = findViewById(R.id.logout_button);
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> {
                getSharedPreferences("AudioGraffitiPrefs", MODE_PRIVATE)
                        .edit().putBoolean("dev_mode_unlocked", false).apply();
                mAuth.signOut();
                Toast.makeText(SettingsActivity.this, "Logged out", Toast.LENGTH_SHORT).show();
                Intent intent = new Intent(SettingsActivity.this, LoginActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeUtils.applyTheme(this);
        loadUserData();
    }

    private String getAvatarKey() {
        FirebaseUser currentUser = mAuth != null ? mAuth.getCurrentUser() : null;
        return currentUser != null ? KEY_LOCAL_AVATAR + "_" + currentUser.getUid() : KEY_LOCAL_AVATAR;
    }

    private void saveAvatarToInternalStorage(Uri imageUri) {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        String uid = currentUser != null ? currentUser.getUid() : "user";

        try {
            File avatarFile = new File(getFilesDir(), "user_avatar_" + uid + ".png");

            InputStream inputStream = getContentResolver().openInputStream(imageUri);
            if (inputStream != null) {
                FileOutputStream fos = new FileOutputStream(avatarFile);
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    fos.write(buffer, 0, bytesRead);
                }
                fos.flush();
                fos.close();
                inputStream.close();

                getSharedPreferences(PROFILE_PREFS, MODE_PRIVATE)
                        .edit().putString(getAvatarKey(), avatarFile.getAbsolutePath()).apply();

                Bitmap bitmap = BitmapFactory.decodeFile(avatarFile.getAbsolutePath());
                if (bitmap != null && firestoreHelper != null && currentUser != null) {
                    Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 200, 200, true);
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    scaled.compress(Bitmap.CompressFormat.PNG, 80, baos);
                    byte[] imageBytes = baos.toByteArray();
                    String base64Image = "data:image/png;base64," + Base64.encodeToString(imageBytes, Base64.NO_WRAP);

                    firestoreHelper.updateAvatarUrlInFirestore(currentUser.getUid(), base64Image);
                }

                if (avatarImageView != null) {
                    Glide.with(this)
                            .load(avatarFile)
                            .circleCrop()
                            .into(avatarImageView);
                }

                Toast.makeText(this, "Avatar photo updated successfully!", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error saving avatar to internal storage", e);
            Toast.makeText(this, "Failed to save avatar photo", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadUserData() {
        FirebaseUser currentUser = mAuth != null ? mAuth.getCurrentUser() : null;
        SharedPreferences prefs = getSharedPreferences(PROFILE_PREFS, MODE_PRIVATE);
        String localAvatarPath = prefs.getString(getAvatarKey(), null);

        if (!TextUtils.isEmpty(localAvatarPath) && avatarImageView != null) {
            File avatarFile = new File(localAvatarPath);
            if (avatarFile.exists()) {
                Glide.with(this)
                        .load(avatarFile)
                        .circleCrop()
                        .into(avatarImageView);
            }
        }

        if (currentUser != null) {
            String email = currentUser.getEmail() != null ? currentUser.getEmail() : "";
            String displayName = currentUser.getDisplayName() != null ? currentUser.getDisplayName() : "User";

            if (emailTextView != null && !TextUtils.isEmpty(email)) {
                emailTextView.setText(email);
            }
            if (usernameTextView != null && !TextUtils.isEmpty(displayName) && !"User".equals(displayName)) {
                usernameTextView.setText(displayName);
            }

            // Fetch latest user details and Base64 Avatar String from Cloud Firestore across all devices!
            if (firestoreHelper != null) {
                firestoreHelper.getUserFromFirestore(currentUser.getUid(), documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        String firestoreName = documentSnapshot.getString("user_name");
                        String firestoreEmail = documentSnapshot.getString("email");
                        String firestoreAvatar = documentSnapshot.getString("avatar_url");

                        if (usernameTextView != null && !TextUtils.isEmpty(firestoreName)) {
                            usernameTextView.setText(firestoreName);
                        }
                        if (emailTextView != null && !TextUtils.isEmpty(firestoreEmail)) {
                            emailTextView.setText(firestoreEmail);
                        }
                        if (!TextUtils.isEmpty(firestoreAvatar) && avatarImageView != null) {
                            if (firestoreAvatar.startsWith("data:image/")) {
                                try {
                                    byte[] decodedBytes = Base64.decode(firestoreAvatar.substring(firestoreAvatar.indexOf(",") + 1), Base64.DEFAULT);
                                    Glide.with(this).load(decodedBytes).circleCrop().into(avatarImageView);
                                } catch (Exception e) {
                                    Log.e(TAG, "Error decoding Base64 avatar", e);
                                }
                            } else {
                                File avatarFile = new File(firestoreAvatar);
                                if (avatarFile.exists()) {
                                    Glide.with(this).load(avatarFile).circleCrop().into(avatarImageView);
                                }
                            }
                        }
                    }
                });
            }
        }
    }
}
