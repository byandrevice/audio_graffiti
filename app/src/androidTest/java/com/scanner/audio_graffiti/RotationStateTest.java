package com.scanner.audio_graffiti;

import android.Manifest;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.media.MediaMetadataRetriever;
import android.os.SystemClock;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import androidx.test.filters.SdkSuppress;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.scanner.audio_graffiti.settings.*;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** Rotation regressions: real map, editable forms, and a real local recording. No posts are sent. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class RotationStateTest {
    @Before public void grantPermissions() throws Exception {
        for (String permission : new String[]{Manifest.permission.RECORD_AUDIO,
                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}) {
            android.os.ParcelFileDescriptor command = InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation().executeShellCommand("pm grant com.scanner.audio_graffiti " + permission);
            try (java.io.InputStream output = new android.os.ParcelFileDescriptor.AutoCloseInputStream(command)) {
                byte[] buffer = new byte[1024];
                while (output.read(buffer) != -1) { }
            }
        }
    }

    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    static void screenshot(String name) throws Exception {
        File directory = InstrumentationRegistry.getInstrumentation().getTargetContext().getExternalFilesDir("rotation-evidence");
        assertNotNull(directory);
        android.graphics.Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull(bitmap);
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(new File(directory, name + ".png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
        }
        bitmap.recycle();
    }

    static void reveal(int id) {
        main(() -> {
            View view = dialogView(id);
            view.requestRectangleOnScreen(new android.graphics.Rect(0, 0, view.getWidth(), view.getHeight()), true);
        });
        main(() -> {
            android.graphics.Rect visible = new android.graphics.Rect();
            assertTrue("Control must be reachable after rotation", dialogView(id).getGlobalVisibleRect(visible));
        });
    }

    private static View dialogView(int id) {
        java.util.List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            View view = roots.get(i).findViewById(id);
            if (view != null) return view;
        }
        throw new AssertionError("Missing view " + id);
    }

    private static EditText editText(View view) {
        if (view instanceof EditText) return (EditText) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                EditText edit = editText(group.getChildAt(i));
                if (edit != null) return edit;
            }
        }
        return null;
    }

    private static EditText dialogInput() {
        java.util.List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            EditText edit = editText(roots.get(i));
            if (edit != null) return edit;
        }
        throw new AssertionError("Missing dialog input");
    }

    static <A extends Activity> void rotate(ActivityScenario<A> scenario, boolean landscape) {
        int requested = landscape ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        int expected = landscape ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT;
        scenario.onActivity(a -> a.setRequestedOrientation(requested));
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (SystemClock.uptimeMillis() < deadline) {
            AtomicReference<Integer> orientation = new AtomicReference<>();
            scenario.onActivity(a -> orientation.set(a.getResources().getConfiguration().orientation));
            if (orientation.get() == expected) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                if ("true".equals(InstrumentationRegistry.getArguments().getString("captureVisuals"))) {
                    AtomicReference<String> screen = new AtomicReference<>();
                    scenario.onActivity(a -> screen.set(a.getClass().getSimpleName()));
                    SystemClock.sleep(300); // Let the orientation transition settle before visual inspection.
                    try { screenshot(screen.get() + (landscape ? "-landscape" : "-portrait")); }
                    catch (Exception e) { throw new AssertionError("Could not capture visual evidence", e); }
                }
                return;
            }
            SystemClock.sleep(100);
        }
        fail("Orientation did not change");
    }

    static MapLibreMap map(ActivityScenario<CampusMapActivity> scenario) throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        AtomicReference<MapLibreMap> result = new AtomicReference<>();
        scenario.onActivity(a -> {
            MapView view = a.findViewById(R.id.maplibre_view);
            assertNotNull("Both orientations must use MapLibre", view);
            view.getMapAsync(m -> m.getStyle(style -> { result.set(m); ready.countDown(); }));
        });
        assertTrue("Campus map style did not load", ready.await(45, TimeUnit.SECONDS));
        return result.get();
    }

    @Test public void liveMapAndCameraSurviveRotation() throws Exception {
        org.junit.Assume.assumeNotNull(com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser());
        try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
            rotate(scenario, false);
            MapLibreMap initial = map(scenario);
            SystemClock.sleep(2000);
            screenshot("map-portrait");
            scenario.onActivity(a -> {
                initial.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(28.6045, -81.1985), 17));
                ((EditText) a.findViewById(R.id.search_input)).setText("Library draft");
            });
            rotate(scenario, true);
            MapLibreMap restored = map(scenario);
            scenario.onActivity(a -> {
                assertEquals(28.6045, restored.getCameraPosition().target.getLatitude(), 0.00001);
                assertEquals(17, restored.getCameraPosition().zoom, 0.01);
                assertEquals("Library draft", ((EditText) a.findViewById(R.id.search_input)).getText().toString());
                assertNotNull(a.findViewById(R.id.campus_record));
                assertTrue("Voice pins and landmarks should load", restored.getMarkers().size() >= 3);
            });
            // The style callback precedes the first rendered tiles on a fresh emulator.
            SystemClock.sleep(5000);
            screenshot("map-landscape");
            rotate(scenario, false);
            map(scenario);
        }
    }

    @Test public void reportingAndAccountDraftsSurviveRotation() {
        try (ActivityScenario<ReportUserActivity> scenario = ActivityScenario.launch(ReportUserActivity.class)) {
            rotate(scenario, false);
            scenario.onActivity(a -> {
                ((EditText) a.findViewById(R.id.details_editText)).setText("Keep these report details");
                ((RadioGroup) a.findViewById(R.id.reportReasons_radioGroup)).check(R.id.reason_privacy);
            });
            rotate(scenario, true);
            scenario.onActivity(a -> {
                assertEquals("Keep these report details", ((EditText) a.findViewById(R.id.details_editText)).getText().toString());
                assertEquals(R.id.reason_privacy, ((RadioGroup) a.findViewById(R.id.reportReasons_radioGroup)).getCheckedRadioButtonId());
                assertEquals("25 / 300", ((TextView) a.findViewById(R.id.charCount_textView)).getText().toString());
            });
        }
        try (ActivityScenario<SettingAccountActivity> scenario = ActivityScenario.launch(SettingAccountActivity.class)) {
            rotate(scenario, false);
            scenario.onActivity(a -> {
                ((EditText) a.findViewById(R.id.userName_edit)).setText("Unsaved rotation name");
                ((EditText) a.findViewById(R.id.email_edit)).setText("draft@example.invalid");
            });
            rotate(scenario, true);
            scenario.onActivity(a -> {
                assertEquals("Unsaved rotation name", ((EditText) a.findViewById(R.id.userName_edit)).getText().toString());
                assertEquals("draft@example.invalid", ((EditText) a.findViewById(R.id.email_edit)).getText().toString());
            });
        }
    }

    @Test public void allSettingsControlsExistInBothOrientations() {
        Class<?>[] screens = { SettingsActivity.class, SettingAccountActivity.class,
                SettingPersonalizationActivity.class, SettingLocationActivity.class,
                SettingNotificationActivity.class, SettingPrivacyActivity.class, SettingHelpActivity.class };
        int[][] controls = { {R.id.option_personalization, R.id.option_privacy},
                {R.id.userName_edit, R.id.update_button, R.id.edit_avatar_badge},
                {R.id.card_color_theme, R.id.switch_eink, R.id.switch_glass, R.id.card_font_size},
                {R.id.switch_gps, R.id.switch_radius},
                {R.id.switch_nearby, R.id.btn_test_notification},
                {R.id.switch_anonymous, R.id.card_blocked_users},
                {R.id.card_faq, R.id.card_report_bug, R.id.card_version_info} };
        for (int i = 0; i < screens.length; i++) {
            @SuppressWarnings("unchecked") Class<Activity> screen = (Class<Activity>) screens[i];
            int[] ids = controls[i];
            try (ActivityScenario<Activity> scenario = ActivityScenario.launch(screen)) {
                for (boolean landscape : new boolean[]{false, true}) {
                    rotate(scenario, landscape);
                    scenario.onActivity(a -> { for (int id : ids) assertNotNull(a.getClass().getSimpleName() + ": " + a.getResources().getResourceEntryName(id), a.findViewById(id)); });
                }
            }
        }
    }

    @Test public void feedbackDialogDraftSurvivesRotation() {
        try (ActivityScenario<SettingHelpActivity> scenario = ActivityScenario.launch(SettingHelpActivity.class)) {
            rotate(scenario, false);
            scenario.onActivity(a -> a.findViewById(R.id.card_report_bug).performClick());
            main(() -> dialogInput().setText("Keep feedback draft"));
            rotate(scenario, true);
            main(() -> assertEquals("Keep feedback draft", dialogInput().getText().toString()));
            main(() -> dialogView(android.R.id.button2).performClick());
        }
    }

    @Test public void privacySwitchAndBlockDraftSurviveRotation() {
        try (ActivityScenario<SettingPrivacyActivity> scenario = ActivityScenario.launch(SettingPrivacyActivity.class)) {
            rotate(scenario, false);
            AtomicReference<Boolean> original = new AtomicReference<>();
            scenario.onActivity(a -> {
                android.widget.CompoundButton toggle = a.findViewById(R.id.switch_anonymous);
                original.set(toggle.isChecked());
                toggle.setChecked(!original.get());
                a.findViewById(R.id.card_blocked_users).performClick();
            });
            main(() -> {
                View add = dialogView(android.R.id.button3);
                if (add.getVisibility() != View.VISIBLE) add = dialogView(android.R.id.button1);
                add.performClick();
            });
            main(() -> dialogInput().setText("rotation-draft"));
            rotate(scenario, true);
            main(() -> assertEquals("rotation-draft", dialogInput().getText().toString()));
            main(() -> dialogView(android.R.id.button2).performClick());
            scenario.onActivity(a -> {
                android.widget.CompoundButton toggle = a.findViewById(R.id.switch_anonymous);
                assertEquals(!original.get(), toggle.isChecked());
                toggle.setChecked(original.get());
            });
        }
    }

    @Test public void recordingStopsIntoSameReviewDraftAcrossRotation() throws Exception {
        org.junit.Assume.assumeNotNull(com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser());
        try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
            rotate(scenario, false);
            scenario.onActivity(a -> a.findViewById(R.id.campus_record).performClick());
            SystemClock.sleep(1600);
            rotate(scenario, true);
            main(() -> assertTrue(((TextView) dialogView(R.id.recorder_message)).getText().toString().contains("screen changed")));
            AtomicReference<String> timer = new AtomicReference<>();
            main(() -> timer.set(((TextView) dialogView(R.id.recorder_clock)).getText().toString()));
            reveal(R.id.recorder_play);
            screenshot("recording-review-landscape");
            File directory = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir(), "voice-drafts");
            File[] drafts = directory.listFiles((dir, name) -> name.endsWith(".m4a"));
            assertNotNull(drafts);
            File latest = null;
            for (File file : drafts) if (latest == null || file.lastModified() > latest.lastModified()) latest = file;
            assertNotNull("Recorded draft must survive", latest);
            MediaMetadataRetriever metadata = new MediaMetadataRetriever();
            metadata.setDataSource(latest.getAbsolutePath());
            assertTrue(Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)) >= 500);
            metadata.release();
            rotate(scenario, false);
            main(() -> assertEquals(timer.get(), ((TextView) dialogView(R.id.recorder_clock)).getText().toString()));
            reveal(R.id.recorder_play);
            screenshot("recording-review-portrait");
            main(() -> dialogView(R.id.recorder_play).performClick());
            main(() -> assertEquals("Pause", ((TextView) dialogView(R.id.recorder_play)).getText().toString()));
            main(() -> dialogView(R.id.btn_cancel_recording).performClick());
            assertFalse("Cancelled draft should be cleaned up", latest.exists());
        }
    }
}
