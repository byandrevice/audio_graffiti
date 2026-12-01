package com.scanner.audio_graffiti;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import androidx.lifecycle.ViewModelProvider;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.scanner.audio_graffiti.ui.ThemeUtils;

/**
 * Handles the Registration Screen (register_page.xml).
 * Registers users with Firebase Authentication and saves user data to Cloud Firestore.
 */
public class RegisterActivity extends AppCompatActivity {

    private EditText emailInput;
    private EditText displayNameInput;
    private EditText passwordInput;
    private EditText confirmPasswordInput;
    private CheckBox termsCheckbox;
    private AuthViewModel authState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.register_page);

        ThemeUtils.applyTheme(this);

        authState = new ViewModelProvider(this).get(AuthViewModel.class);
        emailInput = findViewById(R.id.mail_hint);
        displayNameInput = findViewById(R.id.display_hint);
        passwordInput = findViewById(R.id.pass_hint);
        confirmPasswordInput = findViewById(R.id.cPass_hint);
        termsCheckbox = findViewById(R.id.terms_checkbox);

        // Exit button -> Closes current screen
        View exitButton = findViewById(R.id.exit_button);
        if (exitButton != null) {
            exitButton.setOnClickListener(v -> finish());
        }

        // "CREATE ACCOUNT" button -> Registers with Firebase Auth & saves to Firestore
        Button createAccountButton = findViewById(R.id.createAccountButton);
        if (createAccountButton != null) {
            createAccountButton.setOnClickListener(v -> {
                String email = emailInput != null ? emailInput.getText().toString().trim() : "";
                String displayName = displayNameInput != null ? displayNameInput.getText().toString().trim() : "";
                String password = passwordInput != null ? passwordInput.getText().toString() : "";
                String confirmPassword = confirmPasswordInput != null ? confirmPasswordInput.getText().toString() : "";

                if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    if (emailInput != null) emailInput.setError("Please enter a valid email");
                    Toast.makeText(RegisterActivity.this, "Please enter a valid email", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (TextUtils.isEmpty(displayName)) {
                    if (displayNameInput != null) displayNameInput.setError("Please enter a display name");
                    Toast.makeText(RegisterActivity.this, "Please enter a display name", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (TextUtils.isEmpty(password)) {
                    if (passwordInput != null) passwordInput.setError("Please enter a password");
                    Toast.makeText(RegisterActivity.this, "Please enter a password", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (password.length() < 6) {
                    if (passwordInput != null) passwordInput.setError("Password must be at least 6 characters");
                    Toast.makeText(RegisterActivity.this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (!password.equals(confirmPassword)) {
                    if (confirmPasswordInput != null) confirmPasswordInput.setError("Passwords do not match");
                    Toast.makeText(RegisterActivity.this, "Passwords do not match", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (termsCheckbox != null && !termsCheckbox.isChecked()) {
                    Toast.makeText(RegisterActivity.this, "Please agree to the community guidelines", Toast.LENGTH_SHORT).show();
                    return;
                }

                authState.register(email, displayName, password);
            });
        }

        // "Log in" link -> Opens Login screen
        View loginLink = findViewById(R.id.login_textView);
        if (loginLink != null) {
            loginLink.setOnClickListener(v -> {
                Intent intent = new Intent(RegisterActivity.this, LoginActivity.class);
                startActivity(intent);
                finish();
            });
        }

        authState.getState().observe(this, state -> {
            createAccountButton.setEnabled(!state.busy);
            createAccountButton.setText(state.busy ? "Creating account…" : "CREATE ACCOUNT");
            for (EditText input : new EditText[]{emailInput, displayNameInput, passwordInput, confirmPasswordInput}) {
                input.setEnabled(!state.busy);
            }
            if (termsCheckbox != null) termsCheckbox.setEnabled(!state.busy);
            if (loginLink != null) loginLink.setEnabled(!state.busy);
            if (state.success) {
                Toast.makeText(this, "Account created successfully!", Toast.LENGTH_SHORT).show();
                Intent intent = new Intent(this, CampusMapActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            } else if (state.error != null) {
                Toast.makeText(this, state.error, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeUtils.applyTheme(this);
    }
}
