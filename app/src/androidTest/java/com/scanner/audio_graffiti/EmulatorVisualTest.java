package com.scanner.audio_graffiti;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.scanner.audio_graffiti.settings.SettingAccountActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** Screenshots for manual review; demo Auth only, no live user changes or submitted audio/reports. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class EmulatorVisualTest {
    private static Object value(Object object, String name) {
        try { Field f = object.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(object); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private static void main(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }
    private static View dialogView(int id) {
        java.util.List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            View view = roots.get(i).findViewById(id);
            if (view != null) return view;
        }
        throw new AssertionError("Missing control " + id);
    }

    @Test public void mapAndLocalRecordingInBothOrientations() throws Exception {
        new RotationStateTest().grantPermissions();
        Application application = (Application) InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        FirebaseApp app = FirebaseApp.initializeApp(application, new FirebaseOptions.Builder()
                .setProjectId("demo-audio-graffiti").setApplicationId("1:1234567890:android:0000000000000000")
                .setApiKey("A00000000000000000000000000000000000000").build(), "visual-" + UUID.randomUUID());
        FirebaseAuth auth = FirebaseAuth.getInstance(app); auth.useEmulator("10.0.2.2", 9095);
        Tasks.await(auth.createUserWithEmailAndPassword("visual-" + UUID.randomUUID() + "@example.invalid", "Local-visual-only123!"), 20, TimeUnit.SECONDS);
        Application.ActivityLifecycleCallbacks callbacks = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPostCreated(Activity a, Bundle b) {
                if (a instanceof CampusMapActivity || a instanceof SettingAccountActivity) {
                    try {
                        Field f = a.getClass().getDeclaredField("mAuth");
                        f.setAccessible(true); f.set(a, auth);
                    } catch (Exception e) { throw new AssertionError(e); }
                }
            }
            public void onActivityCreated(Activity a, Bundle b) { }
            public void onActivityStarted(Activity a) { }
            public void onActivityResumed(Activity a) { }
            public void onActivityPaused(Activity a) { }
            public void onActivityStopped(Activity a) { }
            public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            public void onActivityDestroyed(Activity a) { }
        };
        application.registerActivityLifecycleCallbacks(callbacks);
        try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
            java.util.concurrent.atomic.AtomicReference<CampusMapActivity> oldHost = new java.util.concurrent.atomic.AtomicReference<>();
            scenario.onActivity(oldHost::set);
            for (boolean landscape : new boolean[]{false, true}) {
                RotationStateTest.rotate(scenario, landscape);
                RotationStateTest.map(scenario);
                SystemClock.sleep(3000); // Actual map tiles follow the style-ready callback.
                RotationStateTest.screenshot("current-map-" + (landscape ? "landscape" : "portrait"));
            }
            assertTrue("Rotation must destroy the previous map host", oldHost.get().isDestroyed());
            main(() -> {
                try {
                    java.lang.reflect.Method remote = CampusMapActivity.class.getDeclaredMethod("loadBitmapUrlIntoMarker", org.maplibre.android.annotations.Marker.class, String.class);
                    remote.setAccessible(true); remote.invoke(oldHost.get(), null, "https://example.invalid/late-avatar.png");
                    java.lang.reflect.Method local = CampusMapActivity.class.getDeclaredMethod("loadBitmapIntoMarker", org.maplibre.android.annotations.Marker.class, java.io.File.class);
                    local.setAccessible(true); local.invoke(oldHost.get(), null, new java.io.File("unused-late-avatar.png"));
                } catch (Exception e) { throw new AssertionError("Late avatar callbacks must not load into a destroyed host", e); }
            });
            RotationStateTest.rotate(scenario, false);
            scenario.onActivity(a -> a.findViewById(R.id.campus_record).performClick());
            SystemClock.sleep(1600);
            RotationStateTest.screenshot("current-recording-portrait");
            RotationStateTest.rotate(scenario, true);
            main(() -> {
                assertTrue(((TextView) dialogView(R.id.recorder_message)).getText().toString().contains("screen changed"));
            });
            RotationStateTest.map(scenario);
            RotationStateTest.reveal(R.id.recorder_play);
            RotationStateTest.reveal(R.id.btn_send_recording);
            SystemClock.sleep(500);
            RotationStateTest.screenshot("current-review-landscape");
            RotationStateTest.rotate(scenario, false);
            RotationStateTest.map(scenario);
            RotationStateTest.reveal(R.id.btn_send_recording);
            SystemClock.sleep(500);
            RotationStateTest.screenshot("current-review-portrait");
            main(() -> dialogView(R.id.btn_cancel_recording).performClick());
            try (ActivityScenario<SettingAccountActivity> account = ActivityScenario.launch(SettingAccountActivity.class)) {
                RotationStateTest.rotate(account, false);
                account.onActivity(a -> {
                    a.findViewById(R.id.editPassword_button).performClick();
                    ((android.widget.EditText) value(a, "newPasswordField")).setText("rotation-only-no-save");
                    ((android.widget.EditText) value(a, "confirmPasswordField")).setText("rotation-only-no-save");
                });
                RotationStateTest.rotate(account, true);
                account.onActivity(a -> {
                    androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog) value(a, "passwordDialog");
                    assertTrue("Password dialog must survive rotation", dialog.isShowing());
                    assertEquals("rotation-only-no-save", ((android.widget.EditText) value(a, "newPasswordField")).getText().toString());
                    assertEquals("rotation-only-no-save", ((android.widget.EditText) value(a, "confirmPasswordField")).getText().toString());
                    dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
                });
            }
        } finally {
            application.unregisterActivityLifecycleCallbacks(callbacks);
            Tasks.await(auth.getCurrentUser().delete(), 20, TimeUnit.SECONDS);
            app.delete();
        }
    }

    @Test public void signedOutAuthenticationScreensInBothOrientations() throws Exception {
        org.junit.Assume.assumeTrue("Keep a real signed-in account untouched", FirebaseAuth.getInstance().getCurrentUser() == null);
        for (Class<? extends Activity> screen : new Class[]{LoginActivity.class, RegisterActivity.class}) {
            try (ActivityScenario<? extends Activity> scenario = ActivityScenario.launch(screen)) {
                for (boolean landscape : new boolean[]{false, true}) {
                    RotationStateTest.rotate(scenario, landscape);
                    RotationStateTest.screenshot("current-" + screen.getSimpleName() + (landscape ? "-landscape" : "-portrait"));
                }
            }
        }
    }
}
