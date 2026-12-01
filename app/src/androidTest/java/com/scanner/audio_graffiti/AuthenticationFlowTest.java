package com.scanner.audio_graffiti;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.CheckBox;
import android.widget.EditText;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.scanner.audio_graffiti.settings.SettingAccountActivity;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** Opt-in live Firebase checks. Requires a private, disposable-account fixture; otherwise skipped. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class AuthenticationFlowTest {
    private static File fixtureFile() {
        return new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir(), "auth-test-credentials.json");
    }

    private static JSONObject fixture(String phase) throws Exception {
        Assume.assumeTrue("Live-backend test requires an explicit private fixture", fixtureFile().isFile());
        JSONObject value = new JSONObject(new String(Files.readAllBytes(fixtureFile().toPath()), StandardCharsets.UTF_8));
        Assume.assumeTrue("Run each live verification phase explicitly", phase.equals(value.getString("phase")));
        assertTrue("Only the disposable verification account may be used", value.getString("email").startsWith("ag-verification-"));
        assertTrue(value.getString("email").endsWith("@example.invalid"));
        return value;
    }

    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static <A extends Activity> A resumed(Class<A> type, int seconds) {
        AtomicReference<A> result = new AtomicReference<>();
        long deadline = SystemClock.uptimeMillis() + seconds * 1000L;
        do {
            main(() -> {
                for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (type.isInstance(activity)) result.set(type.cast(activity));
                }
            });
            if (result.get() != null) return result.get();
            SystemClock.sleep(200);
        } while (SystemClock.uptimeMillis() < deadline);
        fail("Expected resumed screen: " + type.getSimpleName());
        return null;
    }

    private static void text(Activity activity, int id, String value) {
        ((EditText) activity.findViewById(id)).setText(value);
    }

    private static List<EditText> dialogInputs() {
        List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            View root = roots.get(i);
            if (root.findViewById(android.R.id.button2) != null) {
                List<EditText> edits = new ArrayList<>();
                collect(root, edits);
                return edits;
            }
        }
        throw new AssertionError("Password dialog is not open");
    }

    private static void collect(View view, List<EditText> edits) {
        if (view instanceof EditText) edits.add((EditText) view);
        else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), edits);
        }
    }

    @Test public void registrationNavigationInBothOrientations() {
        prepareSignedOutTest();
        for (int orientation : new int[]{ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE}) {
            try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
                scenario.onActivity(a -> a.setRequestedOrientation(orientation));
                int expected = orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        ? android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        : android.content.res.Configuration.ORIENTATION_PORTRAIT;
                AtomicReference<Integer> actual = new AtomicReference<>();
                long deadline = SystemClock.uptimeMillis() + 10000;
                do {
                    scenario.onActivity(a -> actual.set(a.getResources().getConfiguration().orientation));
                    if (actual.get() == expected) break;
                    SystemClock.sleep(100);
                } while (SystemClock.uptimeMillis() < deadline);
                assertEquals(expected, actual.get().intValue());
                scenario.onActivity(a -> {
                    assertNotNull(a.findViewById(R.id.login_textView));
                    assertNull(a.findViewById(a.getResources().getIdentifier("googleLogin_button", "id", a.getPackageName())));
                    a.findViewById(R.id.login_textView).performClick();
                });
                RegisterActivity registration = resumed(RegisterActivity.class, 10);
                main(() -> {
                    assertNotNull(registration.findViewById(R.id.createAccountButton));
                    registration.finish();
                });
            }
        }
    }

    private static void prepareSignedOutTest() {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        FirebaseUser user = auth.getCurrentUser();
        Assume.assumeTrue("Do not sign an existing user out for a UI test", user == null
                || (user.getEmail() != null && user.getEmail().startsWith("ag-verification-")
                && user.getEmail().endsWith("@example.invalid")));
        if (user != null) auth.signOut();
    }

    @Test public void signedOutCannotStartRecording() throws Exception {
        prepareSignedOutTest();
        android.os.ParcelFileDescriptor command = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("pm grant com.scanner.audio_graffiti android.permission.RECORD_AUDIO");
        try (java.io.InputStream output = new android.os.ParcelFileDescriptor.AutoCloseInputStream(command)) {
            while (output.read() != -1) { }
        }
        try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
            scenario.onActivity(a -> a.findViewById(R.id.campus_record).performClick());
            main(() -> {
                for (View root : WindowInspector.getGlobalWindowViews()) {
                    assertNull("Signed-out users must not open the recorder", root.findViewById(R.id.recorder_stop));
                }
            });
        }
    }

    @Test public void createLogoutAndSignIn() throws Exception {
        JSONObject fixture = fixture("create");
        FirebaseAuth auth = FirebaseAuth.getInstance();
        assertNull("Do not replace an existing signed-in user's session", auth.getCurrentUser());
        String email = fixture.getString("email"), password = fixture.getString("password");
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(a -> {
                text(a, R.id.mail_hint, "invalid-email");
                a.findViewById(R.id.createAccountButton).performClick();
                assertNotNull(((EditText) a.findViewById(R.id.mail_hint)).getError());
                text(a, R.id.mail_hint, email);
                text(a, R.id.display_hint, "Verification Account");
                text(a, R.id.pass_hint, password);
                text(a, R.id.cPass_hint, "mismatch");
                a.findViewById(R.id.createAccountButton).performClick();
                assertNotNull(((EditText) a.findViewById(R.id.cPass_hint)).getError());
                text(a, R.id.cPass_hint, password);
                a.findViewById(R.id.createAccountButton).performClick();
                assertNull(auth.getCurrentUser()); // Guidelines have not been accepted.
                ((CheckBox) a.findViewById(R.id.terms_checkbox)).setChecked(true);
                a.findViewById(R.id.createAccountButton).performClick();
                assertFalse(a.findViewById(R.id.createAccountButton).isEnabled());
                a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            });
            resumed(CampusMapActivity.class, 60);
        }
        FirebaseUser user = auth.getCurrentUser();
        assertNotNull("Registration must produce a real Firebase account", user);
        String uid = user.getUid();
        DocumentSnapshot profile = Tasks.await(FirebaseFirestore.getInstance().collection("users").document(uid).get(Source.SERVER), 30, TimeUnit.SECONDS);
        assertTrue("User profile must exist on the server", profile.exists());
        assertEquals("Verification Account", profile.getString("user_name"));
        assertTrue(email.equals(profile.getString("email")));
        fixture.put("uid", uid);
        Files.write(fixtureFile().toPath(), fixture.toString().getBytes(StandardCharsets.UTF_8));

        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scenario.onActivity(a -> a.findViewById(R.id.logout_button).performClick());
            resumed(LoginActivity.class, 10);
            assertNull(auth.getCurrentUser());
        }
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            scenario.onActivity(a -> {
                assertNull("Fake Google provider must be absent", a.findViewById(a.getResources().getIdentifier("googleLogin_button", "id", a.getPackageName())));
                text(a, R.id.mail_hint, email);
                text(a, R.id.pass_hint, password + "wrong");
                a.findViewById(R.id.loginButton).performClick();
            });
            long deadline = SystemClock.uptimeMillis() + 45000;
            AtomicReference<Boolean> enabled = new AtomicReference<>(false);
            do {
                scenario.onActivity(a -> enabled.set(a.findViewById(R.id.loginButton).isEnabled()));
                if (enabled.get()) break;
                SystemClock.sleep(200);
            } while (SystemClock.uptimeMillis() < deadline);
            assertTrue("Failed login must permit retry", enabled.get());
            assertNull("Wrong password must not authenticate", auth.getCurrentUser());
            scenario.onActivity(a -> {
                assertNotNull(((EditText) a.findViewById(R.id.pass_hint)).getError());
                text(a, R.id.pass_hint, password);
                a.findViewById(R.id.loginButton).performClick();
                a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            });
            resumed(CampusMapActivity.class, 45);
            assertTrue(uid.equals(auth.getCurrentUser().getUid()));
        }
    }

    @Test public void passwordDialogSurvivesRotation() throws Exception {
        fixture("guard");
        assertNotNull(FirebaseAuth.getInstance().getCurrentUser());
        // Verify the signed-in-only password dialog without submitting or changing any password.
        try (ActivityScenario<SettingAccountActivity> scenario = ActivityScenario.launch(SettingAccountActivity.class)) {
            scenario.onActivity(a -> a.findViewById(R.id.editPassword_button).performClick());
            main(() -> {
                assertEquals(2, dialogInputs().size());
                dialogInputs().get(0).setText("private-draft");
                dialogInputs().get(1).setText("private-confirmation");
            });
            scenario.onActivity(a -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            SystemClock.sleep(1500);
            main(() -> {
                assertEquals(2, dialogInputs().size());
                assertTrue("private-draft".contentEquals(dialogInputs().get(0).getText()));
                assertTrue("private-confirmation".contentEquals(dialogInputs().get(1).getText()));
                lastDialogView(android.R.id.button2).performClick();
            });
        }
    }

    @Test public void signInForRelaunch() throws Exception {
        JSONObject fixture = fixture("relaunch");
        prepareSignedOutTest();
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            scenario.onActivity(a -> {
                text(a, R.id.mail_hint, fixture.optString("email"));
                text(a, R.id.pass_hint, fixture.optString("password"));
                a.findViewById(R.id.loginButton).performClick();
            });
            resumed(CampusMapActivity.class, 45);
            assertTrue(fixture.getString("uid").equals(FirebaseAuth.getInstance().getCurrentUser().getUid()));
        }
    }

    @Test public void persistedSessionAfterHostForceStop() throws Exception {
        JSONObject fixture = fixture("relaunch");
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        assertNotNull("Session must survive process death", user);
        assertTrue(fixture.getString("uid").equals(user.getUid()));
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            resumed(CampusMapActivity.class, 15);
        }
        DocumentSnapshot profile = Tasks.await(FirebaseFirestore.getInstance().collection("users").document(user.getUid()).get(Source.SERVER), 30, TimeUnit.SECONDS);
        assertTrue("Server profile must persist across full relaunch", profile.exists());
    }

    @Test public void lostSessionKeepsDraftWithoutPosting() throws Exception {
        JSONObject fixture = fixture("guard");
        FirebaseAuth auth = FirebaseAuth.getInstance();
        assertNotNull(auth.getCurrentUser());
        assertTrue(fixture.getString("email").equals(auth.getCurrentUser().getEmail()));
        try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
            scenario.onActivity(a -> a.findViewById(R.id.campus_record).performClick());
            SystemClock.sleep(1600);
            main(() -> lastDialogView(R.id.recorder_stop).performClick());
            auth.signOut();
            main(() -> lastDialogView(R.id.btn_send_recording).performClick());
            main(() -> {
                assertEquals("Rejected posting must leave the draft open", View.VISIBLE, lastDialogView(R.id.recorder_play).getVisibility());
                lastDialogView(R.id.btn_cancel_recording).performClick();
            });
        } finally {
            Tasks.await(auth.signInWithEmailAndPassword(fixture.getString("email"), fixture.getString("password")), 30, TimeUnit.SECONDS);
            main(() -> { });
            SystemClock.sleep(500);
        }
    }

    private static View lastDialogView(int id) {
        List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            View view = roots.get(i).findViewById(id);
            if (view != null) return view;
        }
        throw new AssertionError("Missing draft control " + id);
    }

    @Test public void removeDisposableVerificationAccount() throws Exception {
        JSONObject fixture = fixture("cleanup");
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) user = Tasks.await(FirebaseAuth.getInstance().signInWithEmailAndPassword(
                fixture.getString("email"), fixture.getString("password")), 30, TimeUnit.SECONDS).getUser();
        assertNotNull(user);
        assertTrue("Delete only our own disposable account", fixture.getString("email").equals(user.getEmail()));
        Tasks.await(user.reauthenticate(EmailAuthProvider.getCredential(fixture.getString("email"), fixture.getString("password"))), 30, TimeUnit.SECONDS);
        Tasks.await(FirebaseFirestore.getInstance().collection("users").document(user.getUid()).delete(), 30, TimeUnit.SECONDS);
        Tasks.await(user.delete(), 30, TimeUnit.SECONDS);
        FirebaseAuth.getInstance().signOut();
        assertNull(FirebaseAuth.getInstance().getCurrentUser());
        assertTrue(fixtureFile().delete());
        main(() -> { });
    }
}
