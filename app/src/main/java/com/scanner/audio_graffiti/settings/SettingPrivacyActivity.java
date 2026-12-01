package com.scanner.audio_graffiti.settings;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.scanner.audio_graffiti.R;
import com.scanner.audio_graffiti.repository.BlockRepository;
import com.scanner.audio_graffiti.ui.ThemeUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Handles Privacy & Safety Sub-Settings Screen (setting_privacy_page.xml).
 * Configures live anonymous voice drops, UCF student filters, and real-time blocked account management.
 */
public class SettingPrivacyActivity extends AppCompatActivity {

    private AlertDialog blockDialog;
    private EditText usernameInput;
    private String restoredDraft;


    private static final String PREFS_NAME = "privacy_prefs";

    private MaterialSwitch switchAnonymous;
    private MaterialSwitch switchStudentsOnly;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.setting_privacy_page);

        ThemeUtils.applyTheme(this);
        if (savedInstanceState != null && savedInstanceState.getBoolean("block_dialog")) {
            restoredDraft = savedInstanceState.getString("block_draft", "");
            getWindow().getDecorView().post(this::showAddBlockUserDialog);
        }

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        // Circular Back Button -> Returns to Settings main screen
        View backButton = findViewById(R.id.back_button_card);
        if (backButton != null) {
            backButton.setOnClickListener(v -> finish());
        }

        switchAnonymous = findViewById(R.id.switch_anonymous);
        switchStudentsOnly = findViewById(R.id.switch_students_only);

        if (switchAnonymous != null) {
            switchAnonymous.setChecked(prefs.getBoolean("anonymous_memos", false));
            switchAnonymous.setOnCheckedChangeListener((buttonView, isChecked) -> {
                prefs.edit().putBoolean("anonymous_memos", isChecked).apply();
                Toast.makeText(this, isChecked ? "Anonymous voice drops enabled" : "Username visible on drops", Toast.LENGTH_SHORT).show();
            });
        }

        if (switchStudentsOnly != null) {
            switchStudentsOnly.setChecked(prefs.getBoolean("students_only", true));
            switchStudentsOnly.setOnCheckedChangeListener((buttonView, isChecked) -> {
                prefs.edit().putBoolean("students_only", isChecked).apply();
                Toast.makeText(this, isChecked ? "UCF verified students filter enabled" : "Public voice drop visibility enabled", Toast.LENGTH_SHORT).show();
            });
        }

        // Blocked Accounts Card
        View cardBlockedUsers = findViewById(R.id.card_blocked_users);
        if (cardBlockedUsers != null) {
            cardBlockedUsers.setOnClickListener(v -> showBlockedUsersDialog());
        }
    }

    private void showBlockedUsersDialog() {
        Set<String> blockedSet = BlockRepository.getBlockedUsers(this);
        List<String> blockedList = new ArrayList<>(blockedSet);

        if (blockedList.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Blocked Accounts")
                    .setMessage("No accounts currently blocked.\n\nTo block or mute a user, tap '+ Block Account' below or report their voice drop.")
                    .setPositiveButton("OK", (dialog, which) -> dialog.dismiss())
                    .setNeutralButton("+ Block Account", (dialog, which) -> showAddBlockUserDialog())
                    .show();
        } else {
            String[] items = new String[blockedList.size()];
            for (int i = 0; i < blockedList.size(); i++) {
                items[i] = blockedList.get(i) + " (Tap to Unblock)";
            }

            new AlertDialog.Builder(this)
                    .setTitle("Blocked Accounts (" + blockedList.size() + ")")
                    .setItems(items, (dialog, which) -> {
                        String userToUnblock = blockedList.get(which);
                        BlockRepository.unblockUser(SettingPrivacyActivity.this, userToUnblock);
                        Toast.makeText(SettingPrivacyActivity.this, "Unblocked " + userToUnblock, Toast.LENGTH_SHORT).show();
                        showBlockedUsersDialog();
                    })
                    .setPositiveButton("+ Block Account", (dialog, which) -> showAddBlockUserDialog())
                    .setNegativeButton("Close", null)
                    .show();
        }
    }

    private void showAddBlockUserDialog() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int paddingPx = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);

        usernameInput = new EditText(this);
        usernameInput.setHint("Enter username (e.g. @campusknight)");
        container.addView(usernameInput);
        if (restoredDraft != null) usernameInput.setText(restoredDraft);
        restoredDraft = null;

        blockDialog = new AlertDialog.Builder(this)
                .setTitle("Block Account")
                .setMessage("Blocked accounts will be muted and hidden from your UCF campus map.")
                .setView(container)
                .setPositiveButton("Block", (dialog, which) -> {
                    String handle = usernameInput.getText().toString().trim();
                    if (!TextUtils.isEmpty(handle)) {
                        BlockRepository.blockUser(SettingPrivacyActivity.this, handle);
                        Toast.makeText(SettingPrivacyActivity.this, "Blocked " + handle, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(SettingPrivacyActivity.this, "Username cannot be empty", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (blockDialog != null && blockDialog.isShowing()) {
            state.putBoolean("block_dialog", true);
            state.putString("block_draft", usernameInput.getText().toString());
        }
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        if (blockDialog != null) blockDialog.dismiss();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeUtils.applyTheme(this);
    }
}
