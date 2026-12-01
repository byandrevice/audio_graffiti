package com.scanner.audio_graffiti;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import androidx.lifecycle.ViewModelProvider;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.scanner.audio_graffiti.ui.ThemeUtils;

/**
 * Handles the Login Screen (login_page.xml).
 * Performs Firebase Authentication and navigates to the Campus Map screen.
 */
public class LoginActivity extends AppCompatActivity {

    private EditText emailInput;
    private EditText passwordInput;
    private FirebaseAuth mAuth;
    private AuthViewModel authState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.login_page);

        ThemeUtils.applyTheme(this);

        mAuth = FirebaseAuth.getInstance();
        if (mAuth.getCurrentUser() != null) {
            openMap();
            return;
        }
        authState = new ViewModelProvider(this).get(AuthViewModel.class);
        emailInput = findViewById(R.id.mail_hint);
        passwordInput = findViewById(R.id.pass_hint);

        // Exit button -> Closes screen
        View exitButton = findViewById(R.id.exit_button);
        if (exitButton != null) {
            exitButton.setOnClickListener(v -> finish());
        }

        // "LOG IN" button -> Authenticates with Firebase Auth
        Button loginButton = findViewById(R.id.loginButton);
        if (loginButton != null) {
            loginButton.setOnClickListener(v -> {
                String email = emailInput != null ? emailInput.getText().toString().trim() : "";
                String password = passwordInput != null ? passwordInput.getText().toString() : "";

                if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    if (emailInput != null) emailInput.setError("Please enter a valid email");
                    Toast.makeText(LoginActivity.this, "Please enter a valid email", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (TextUtils.isEmpty(password)) {
                    if (passwordInput != null) passwordInput.setError("Please enter your password");
                    Toast.makeText(LoginActivity.this, "Please enter your password", Toast.LENGTH_SHORT).show();
                    return;
                }

                authState.signIn(email, password);
            });
        }

        // "Create an account" link -> Opens Register screen
        View createAccountLink = findViewById(R.id.login_textView);
        if (createAccountLink != null) {
            createAccountLink.setOnClickListener(v -> {
                Intent intent = new Intent(LoginActivity.this, RegisterActivity.class);
                startActivity(intent);
            });
        }

        authState.getState().observe(this, state -> {
            loginButton.setEnabled(!state.busy);
            loginButton.setText(state.busy ? "Signing in…" : "LOG IN");
            emailInput.setEnabled(!state.busy);
            passwordInput.setEnabled(!state.busy);
            if (createAccountLink != null) createAccountLink.setEnabled(!state.busy);
            if (state.success) openMap();
            else if (state.error != null) {
                passwordInput.setError("Sign-in failed. Check your details and try again.");
                Toast.makeText(this, state.error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void openMap() {
        Intent intent = new Intent(this, CampusMapActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeUtils.applyTheme(this);
    }
}
