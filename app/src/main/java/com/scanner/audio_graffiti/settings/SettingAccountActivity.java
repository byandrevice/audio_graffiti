package com.scanner.audio_graffiti.settings;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.scanner.audio_graffiti.LoginActivity;
import com.scanner.audio_graffiti.R;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.ui.ThemeUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Handles Account Profile Screen (setting_account_page.xml).
 * Connects Firebase Auth & Cloud Firestore for profile updates, internal file avatar selection, in-app password changes, account deletion, and log out.
 */
public class SettingAccountActivity extends AppCompatActivity {

    private static final String TAG = "SettingAccountActivity";
    private static final String PROFILE_PREFS = "profile_prefs";
    private static final String KEY_LOCAL_AVATAR = "saved_avatar_path";

    private EditText userNameEdit;
    private EditText emailEdit;
    private TextView usernameTextView;
    private TextView emailTextView;
    private ImageView avatarImageView;

    private FirebaseAuth mAuth;
    private FirestoreHelper firestoreHelper;
    private boolean restoredForm = false;
    private AlertDialog passwordDialog;
    private EditText newPasswordField;
    private EditText confirmPasswordField;
    private String restoredPassword;
    private String restoredConfirmation;

    // Gallery / Photo Picker Launcher for Avatar selection
    private final ActivityResultLauncher<String> avatarPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    saveAvatarToInternalStorage(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.setting_account_page);

        ThemeUtils.applyTheme(this);

        mAuth = FirebaseAuth.getInstance();
        firestoreHelper = new FirestoreHelper();

        userNameEdit = findViewById(R.id.userName_edit);
        emailEdit = findViewById(R.id.email_edit);
        usernameTextView = findViewById(R.id.username_textView);
        emailTextView = findViewById(R.id.email_textView);
        avatarImageView = findViewById(R.id.avatar_imageView);

        if (savedInstanceState != null) {
            restoredForm = savedInstanceState.getBoolean("account_form_dirty", false);
        }

        loadAccountData();
        if (savedInstanceState != null && savedInstanceState.getBoolean("password_dialog")) {
            restoredPassword = savedInstanceState.getString("password_draft", "");
            restoredConfirmation = savedInstanceState.getString("password_confirmation", "");
            getWindow().getDecorView().post(this::showChangePasswordDialog);
        }

        // Circular Back Button -> Returns to Settings main screen
        View backButton = findViewById(R.id.back_button_card);
        if (backButton != null) {
            backButton.setOnClickListener(v -> finish());
        }

        // Edit Avatar Badge & Avatar Image Click -> Opens Photo Picker
        View editAvatarBadge = findViewById(R.id.edit_avatar_badge);
        View avatarContainer = findViewById(R.id.avatar_container);

        View.OnClickListener avatarClickListener = v -> avatarPickerLauncher.launch("image/*");

        if (editAvatarBadge != null) editAvatarBadge.setOnClickListener(avatarClickListener);
        if (avatarContainer != null) avatarContainer.setOnClickListener(avatarClickListener);
        if (avatarImageView != null) avatarImageView.setOnClickListener(avatarClickListener);

        // Delete Account Link -> Confirmation Dialog & Deletion
        TextView deleteAccountLink = findViewById(R.id.deleteAccount_textLink);
        if (deleteAccountLink != null) {
            deleteAccountLink.setOnClickListener(v -> showDeleteAccountDialog());
        }

        // Update Button -> Saves profile changes to Firebase Auth & Cloud Firestore
        Button updateButton = findViewById(R.id.update_button);
        if (updateButton != null) {
            updateButton.setOnClickListener(v -> handleProfileUpdate());
        }

        // Edit Password Button -> Opens In-App Password Change Dialog
        Button editPasswordButton = findViewById(R.id.editPassword_button);
        if (editPasswordButton != null) {
            editPasswordButton.setOnClickListener(v -> showChangePasswordDialog());
        }

        // Log Out Button -> Signs out and clears backstack
        Button logoutButton = findViewById(R.id.logout_button_account);
        if (logoutButton != null) {
            logoutButton.setOnClickListener(v -> handleLogout());
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        boolean dirty = (userNameEdit != null && userNameEdit.getText().length() > 0)
                || (emailEdit != null && emailEdit.getText().length() > 0);
        outState.putBoolean("account_form_dirty", dirty);
        if (passwordDialog != null && passwordDialog.isShowing()) {
            outState.putBoolean("password_dialog", true);
            outState.putString("password_draft", newPasswordField.getText().toString());
            outState.putString("password_confirmation", confirmPasswordField.getText().toString());
        }
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeUtils.applyTheme(this);
        loadAccountData();
    }

    private String getAvatarKey() {
        FirebaseUser currentUser = mAuth != null ? mAuth.getCurrentUser() : null;
        return currentUser != null ? KEY_LOCAL_AVATAR + "_" + currentUser.getUid() : KEY_LOCAL_AVATAR;
    }

    private void loadAccountData() {
        FirebaseUser currentUser = mAuth != null ? mAuth.getCurrentUser() : null;
        SharedPreferences prefs = getSharedPreferences(PROFILE_PREFS, MODE_PRIVATE);
        String localAvatarPath = prefs.getString(getAvatarKey(), null);

        // Load saved internal avatar file if available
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

            if (emailEdit != null && !restoredForm) emailEdit.setText(email);
            if (emailTextView != null) emailTextView.setText(email);
            if (userNameEdit != null && !restoredForm) userNameEdit.setText(displayName);
            if (usernameTextView != null) usernameTextView.setText(displayName);

            // Fetch latest user details and Avatar Base64 Image String from Cloud Firestore across all devices!
            firestoreHelper.getUserFromFirestore(currentUser.getUid(), documentSnapshot -> {
                if (documentSnapshot.exists()) {
                    String firestoreName = documentSnapshot.getString("user_name");
                    String firestoreEmail = documentSnapshot.getString("email");
                    String firestoreAvatar = documentSnapshot.getString("avatar_url");

                    if (!TextUtils.isEmpty(firestoreName)) {
                        if (userNameEdit != null && !restoredForm) userNameEdit.setText(firestoreName);
                        if (usernameTextView != null) usernameTextView.setText(firestoreName);
                    }
                    if (!TextUtils.isEmpty(firestoreEmail)) {
                        if (emailEdit != null && !restoredForm) emailEdit.setText(firestoreEmail);
                        if (emailTextView != null) emailTextView.setText(firestoreEmail);
                    }
                    if (!TextUtils.isEmpty(firestoreAvatar) && avatarImageView != null) {
                        if (firestoreAvatar.startsWith("data:image/")) {
                            byte[] decodedBytes = Base64.decode(firestoreAvatar.substring(firestoreAvatar.indexOf(",") + 1), Base64.DEFAULT);
                            Glide.with(this).load(decodedBytes).circleCrop().into(avatarImageView);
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

                // Save internal file path to SharedPreferences & sync Base64 String with Cloud Firestore across devices!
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

                // Load internal file directly into ImageView using Glide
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

    private void handleProfileUpdate() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(this, "No user logged in", Toast.LENGTH_SHORT).show();
            return;
        }

        String updatedName = userNameEdit != null ? userNameEdit.getText().toString().trim() : "";
        String updatedEmail = emailEdit != null ? emailEdit.getText().toString().trim() : "";

        if (TextUtils.isEmpty(updatedName)) {
            if (userNameEdit != null) userNameEdit.setError("Name cannot be empty");
            return;
        }

        if (TextUtils.isEmpty(updatedEmail)) {
            if (emailEdit != null) emailEdit.setError("Email cannot be empty");
            return;
        }

        // Update Firebase Auth Display Name
        UserProfileChangeRequest profileUpdates = new UserProfileChangeRequest.Builder()
                .setDisplayName(updatedName)
                .build();

        currentUser.updateProfile(profileUpdates).addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                Log.d(TAG, "User profile display name updated.");
            }
        });

        // Save updates to Firestore
        firestoreHelper.updateUserInFirestore(currentUser.getUid(), updatedName, updatedEmail);

        if (usernameTextView != null) usernameTextView.setText(updatedName);
        if (emailTextView != null) emailTextView.setText(updatedEmail);

        Toast.makeText(this, "Profile updated successfully!", Toast.LENGTH_SHORT).show();
    }

    private void showChangePasswordDialog() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(this, "No user logged in", Toast.LENGTH_SHORT).show();
            return;
        }

        // Container layout
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int paddingPx = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);

        // New Password Field
        final EditText newPasswordInput = new EditText(this);
        newPasswordInput.setHint("New Password (min 6 chars)");
        newPasswordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(newPasswordInput);

        // Confirm Password Field
        final EditText confirmPasswordInput = new EditText(this);
        confirmPasswordInput.setHint("Confirm New Password");
        confirmPasswordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = (int) (12 * getResources().getDisplayMetrics().density);
        confirmPasswordInput.setLayoutParams(params);
        container.addView(confirmPasswordInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Edit Password")
                .setView(container)
                .setPositiveButton("Save Password", null)
                .setNegativeButton("Cancel", (dialogInterface, i) -> dialogInterface.dismiss())
                .create();

        newPasswordField = newPasswordInput;
        confirmPasswordField = confirmPasswordInput;
        if (restoredPassword != null) newPasswordInput.setText(restoredPassword);
        if (restoredConfirmation != null) confirmPasswordInput.setText(restoredConfirmation);
        restoredPassword = null;
        restoredConfirmation = null;
        passwordDialog = dialog;
        dialog.show();

        // Custom listener so dialog stays open on validation error
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String newPassword = newPasswordInput.getText().toString().trim();
            String confirmPassword = confirmPasswordInput.getText().toString().trim();

            if (TextUtils.isEmpty(newPassword)) {
                newPasswordInput.setError("Please enter a new password");
                return;
            }

            if (newPassword.length() < 6) {
                newPasswordInput.setError("Password must be at least 6 characters");
                return;
            }

            if (!newPassword.equals(confirmPassword)) {
                confirmPasswordInput.setError("Passwords do not match");
                return;
            }

            currentUser.updatePassword(newPassword).addOnCompleteListener(task -> {
                if (task.isSuccessful()) {
                    Toast.makeText(SettingAccountActivity.this, "Password updated successfully!", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                } else {
                    Exception e = task.getException();
                    String errorMsg = e != null ? e.getMessage() : "Password update failed";
                    Log.e(TAG, "Update password failed", e);
                    Toast.makeText(SettingAccountActivity.this, "Error: " + errorMsg, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void showDeleteAccountDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Delete Account")
                .setMessage("Are you sure you want to permanently delete your account and all data? This action cannot be undone.")
                .setPositiveButton("Delete", (dialog, which) -> {
                    FirebaseUser currentUser = mAuth.getCurrentUser();
                    if (currentUser != null) {
                        String uid = currentUser.getUid();
                        firestoreHelper.deleteUserFromFirestore(uid);

                        currentUser.delete().addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                Toast.makeText(SettingAccountActivity.this, "Account deleted", Toast.LENGTH_SHORT).show();
                                handleLogout();
                            } else {
                                String errorMsg = task.getException() != null ? task.getException().getMessage() : "Account deletion failed";
                                Toast.makeText(SettingAccountActivity.this, "Failed to delete account: " + errorMsg, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void handleLogout() {
        mAuth.signOut();
        Toast.makeText(this, "Logged out", Toast.LENGTH_SHORT).show();
        Intent intent = new Intent(SettingAccountActivity.this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (passwordDialog != null) passwordDialog.dismiss();
        super.onDestroy();
    }

}
