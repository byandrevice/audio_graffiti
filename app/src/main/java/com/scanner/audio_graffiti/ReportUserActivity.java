package com.scanner.audio_graffiti;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.ui.ThemeUtils;

/**
 * Handles the Report User Screen (report_user_page.xml).
 * Connects back, cancel, live character counter, radio reasons, and saves real reports to Cloud Firestore with Spring Color Theme support.
 */
public class ReportUserActivity extends AppCompatActivity {

    private TextView usernameTextView;
    private TextView userContextTextView;
    private TextView charCountTextView;
    private EditText detailsEditText;
    private RadioGroup reportReasonsRadioGroup;
    private Button submitReportButton;

    private FirestoreHelper firestoreHelper;
    private FirebaseAuth mAuth;

    private String reportedUser = "@campusknight";
    private String reportedPostId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.report_user_page);

        mAuth = FirebaseAuth.getInstance();
        firestoreHelper = new FirestoreHelper();

        usernameTextView = findViewById(R.id.username_textView);
        userContextTextView = findViewById(R.id.userContext_textView);
        charCountTextView = findViewById(R.id.charCount_textView);
        detailsEditText = findViewById(R.id.details_editText);
        reportReasonsRadioGroup = findViewById(R.id.reportReasons_radioGroup);
        submitReportButton = findViewById(R.id.submitReport_button);

        // Radio buttons are inside cards in both layouts, so wire their group explicitly.
        for (int id : new int[]{R.id.reason_harassment, R.id.reason_hate, R.id.reason_spam, R.id.reason_privacy}) {
            findViewById(id).setOnClickListener(v -> reportReasonsRadioGroup.check(v.getId()));
        }
        reportReasonsRadioGroup.check(R.id.reason_harassment);

        // Apply active Spring Color Theme
        ThemeUtils.applyTheme(this);

        // Read reported user/drop info from Intent Extras
        if (getIntent() != null) {
            reportedPostId = getIntent().getStringExtra("reported_post_id");
            String intentUser = getIntent().getStringExtra("reported_user_name");
            String intentContext = getIntent().getStringExtra("reported_drop_title");

            if (!TextUtils.isEmpty(intentUser)) {
                reportedUser = intentUser.startsWith("@") ? intentUser : "@" + intentUser;
                if (usernameTextView != null) usernameTextView.setText(reportedUser);
            }

            if (!TextUtils.isEmpty(intentContext) && userContextTextView != null) {
                userContextTextView.setText(intentContext);
            }
        }

        // Live Character Counter Listener (0 / 300)
        if (detailsEditText != null && charCountTextView != null) {
            detailsEditText.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    int len = s != null ? s.length() : 0;
                    charCountTextView.setText(len + " / 300");
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        // Back arrow button -> Closes report screen
        View backButton = findViewById(R.id.back_button);
        if (backButton != null) {
            backButton.setOnClickListener(v -> finish());
        }

        // Cancel button -> Closes report screen
        View cancelButton = findViewById(R.id.cancel_button);
        if (cancelButton != null) {
            cancelButton.setOnClickListener(v -> finish());
        }

        // Submit Report button -> Saves real report to Cloud Firestore
        if (submitReportButton != null) {
            submitReportButton.setOnClickListener(v -> handleReportSubmission());
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt("report_reason", reportReasonsRadioGroup.getCheckedRadioButtonId());
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        reportReasonsRadioGroup.check(state.getInt("report_reason", R.id.reason_harassment));
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeUtils.applyTheme(this);
    }

    private void handleReportSubmission() {
        String selectedReason = "Harassment or bullying";

        if (reportReasonsRadioGroup != null) {
            int selectedId = reportReasonsRadioGroup.getCheckedRadioButtonId();
            if (selectedId != -1) {
                RadioButton selectedRadio = findViewById(selectedId);
                if (selectedRadio != null) {
                    selectedReason = selectedRadio.getText().toString();
                }
            }
        }

        String details = detailsEditText != null ? detailsEditText.getText().toString().trim() : "";
        String reporterUid = (mAuth != null && mAuth.getCurrentUser() != null) ? mAuth.getCurrentUser().getUid() : "anonymous";

        // Save report record to Cloud Firestore
        firestoreHelper.saveReportToFirestore(reporterUid, reportedUser, reportedPostId, selectedReason, details);

        Toast.makeText(this, "🛡️ Report submitted! Thank you for keeping UCF safe.", Toast.LENGTH_LONG).show();
        finish();
    }
}
