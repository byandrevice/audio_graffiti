package com.scanner.audio_graffiti;

import android.app.Activity;
import android.media.MediaPlayer;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.scanner.audio_graffiti.repository.VoiceDropRepository;
import com.scanner.audio_graffiti.ui.VoiceCommentsSheet;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapView;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** Local Auth/Firestore emulators only; never creates a live post, like, reply or account. Run in its own instrumentation process. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class PostIdentityTest {
    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static Object field(Object instance, String name) {
        try {
            Field field = instance.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(instance);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private static void setField(Object instance, String name, Object value) {
        try {
            Field field = instance.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(instance, value);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private static void call(Object instance, String name, Object... args) {
        try {
            for (Method method : instance.getClass().getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                    method.setAccessible(true);
                    method.invoke(instance, args);
                    return;
                }
            }
            throw new AssertionError("Missing method " + name);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private static View dialogView(int id) {
        List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            View view = roots.get(i).findViewById(id);
            if (view != null) return view;
        }
        throw new AssertionError("Missing control " + id);
    }

    private static File clip(int seconds) throws Exception {
        int samples = seconds * 8000;
        ByteBuffer data = ByteBuffer.allocate(44 + samples).order(ByteOrder.LITTLE_ENDIAN);
        data.put("RIFF".getBytes()).putInt(36 + samples).put("WAVEfmt ".getBytes()).putInt(16);
        data.putShort((short) 1).putShort((short) 1).putInt(8000).putInt(8000).putShort((short) 1).putShort((short) 8);
        data.put("data".getBytes()).putInt(samples);
        while (data.hasRemaining()) data.put((byte) 128);
        File file = File.createTempFile("identity-clip-", ".wav", InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());
        Files.write(file.toPath(), data.array());
        return file;
    }

    private static void assertPlaying(ActivityScenario<CampusMapActivity> scenario, int expectedDuration) throws Exception {
        CountDownLatch playing = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger measured = new java.util.concurrent.atomic.AtomicInteger();
        scenario.onActivity(a -> {
            android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
            long deadline = android.os.SystemClock.elapsedRealtime() + 5000;
            handler.post(new Runnable() {
                @Override public void run() {
                    MediaPlayer player = (MediaPlayer) field(a, "dropPlayer");
                    if (player != null && player.isPlaying()) {
                        measured.set(player.getDuration());
                        player.pause(); // Freeze the short fixture before ActivityScenario's idle wait can miss it.
                        playing.countDown();
                    } else if (android.os.SystemClock.elapsedRealtime() < deadline) handler.postDelayed(this, 20);
                }
            });
            dialogView(R.id.btn_play_drop).performClick();
        });
        assertTrue("Selected clip must actually play", playing.await(8, TimeUnit.SECONDS));
        assertEquals(expectedDuration, measured.get());
    }

    @Test public void identicalTitlesKeepSeparateAudioRepliesLikesOwnershipAndTargets() throws Exception {
        for (String permission : new String[]{"android.permission.RECORD_AUDIO", "android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION"}) {
            android.os.ParcelFileDescriptor command = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .executeShellCommand("pm grant com.scanner.audio_graffiti " + permission);
            try (java.io.InputStream output = new android.os.ParcelFileDescriptor.AutoCloseInputStream(command)) {
                while (output.read() != -1) { }
            }
        }
        FirebaseApp testApp = FirebaseApp.initializeApp(InstrumentationRegistry.getInstrumentation().getTargetContext(),
                new FirebaseOptions.Builder().setApplicationId("1:1234567890:android:0000000000000000").setApiKey("A00000000000000000000000000000000000000")
                        .setProjectId("demo-audio-graffiti").build(), "identity-test-" + UUID.randomUUID());
        assertNotNull(testApp);
        FirebaseAuth auth = FirebaseAuth.getInstance(testApp);
        auth.useEmulator("10.0.2.2", 9095);
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        db.useEmulator("10.0.2.2", 8085); // Bao's new repository sync must remain local in this regression.
        Tasks.await(db.disableNetwork(), 10, TimeUnit.SECONDS);
        File firstClip = clip(1), secondClip = clip(2);
        String first = "identity-a-" + UUID.randomUUID(), second = "identity-b-" + UUID.randomUUID();
        String other = "identity-other-" + UUID.randomUUID(), legacy = "identity-legacy-" + UUID.randomUUID();
        try {
            Tasks.await(auth.createUserWithEmailAndPassword("identity-" + UUID.randomUUID() + "@example.invalid", "Local-emulator-only123!"), 20, TimeUnit.SECONDS);
            String uid = auth.getCurrentUser().getUid();
            String title = "Drop by Duplicate (" + auth.getCurrentUser().getEmail() + ")";
            try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
                CountDownLatch ready = new CountDownLatch(1);
                scenario.onActivity(a -> ((MapView) a.findViewById(R.id.maplibre_view)).getMapAsync(m -> m.getStyle(style -> ready.countDown())));
                assertTrue("Map style must load", ready.await(45, TimeUnit.SECONDS));
                scenario.onActivity(a -> {
                    setField(a, "mAuth", auth); // Test-only account; preserve the app's existing signed-in user.
                    call(a, "stopGpsUpdates"); // Freeze proximity without enabling Bao's explicit developer-delete override.
                    LatLng position = (LatLng) field(a, "currentSimulatedTarget");
                    call(a, "addVoicePinMarker", first, uid, position, title, "First post", firstClip.getAbsolutePath());
                    call(a, "addVoicePinMarker", second, uid, position, title, "Second post", secondClip.getAbsolutePath());
                    call(a, "addVoicePinMarker", other, "different-uid", position, title, "Someone else's post", secondClip.getAbsolutePath());
                    call(a, "addVoicePinMarker", legacy, null, position, title, "Legacy owner unknown", secondClip.getAbsolutePath());
                    Map<?, ?> pins = (Map<?, ?>) field(a, "voicePins");
                    int count = pins.size();
                    Object marker = field(pins.get(first), "marker");
                    call(a, "addVoicePinMarker", first, uid, position, title, "Updated first post", firstClip.getAbsolutePath());
                    assertEquals("Updating one document must not add another pin", count, pins.size());
                    assertSame(marker, field(pins.get(first), "marker"));
                    call(a, "showDropCalloutSheet", pins.get(first));
                });
                main(() -> {
                    assertEquals(View.VISIBLE, dialogView(R.id.btn_delete_drop).getVisibility());
                });
                assertPlaying(scenario, 1000);
                main(() -> dialogView(R.id.btn_reply_drop).performClick());
                main(() -> {
                    assertEquals(title, ((TextView) dialogView(R.id.memo_title)).getText().toString());
                    dialogView(R.id.btn_like_memo).performClick();
                });
                scenario.onActivity(a -> {
                    assertEquals(1, VoiceDropRepository.getLikes(a, first));
                    assertEquals(0, VoiceDropRepository.getLikes(a, second));
                    VoiceDropRepository.addComment(a, first, new VoiceCommentsSheet.CommentItem("Test", "0:01", null, 0));
                });
                main(() -> dialogView(R.id.btn_record_comment).performClick());
                scenario.onActivity(a -> assertEquals(first, field(a, "recordingParentId")));
                main(() -> dialogView(R.id.btn_cancel_recording).performClick());
                scenario.onActivity(a -> call(a, "showCommentsSheet", second, title, "Second post"));
                main(() -> assertEquals("0 comments", ((TextView) dialogView(R.id.text_comments_count)).getText().toString()));
                // Close the comments sheet by starting its record action, then cancel its draft.
                main(() -> dialogView(R.id.btn_record_comment).performClick());
                main(() -> dialogView(R.id.btn_cancel_recording).performClick());
                scenario.onActivity(a -> {
                    Map<?, ?> pins = (Map<?, ?>) field(a, "voicePins");
                    call(a, "showDropCalloutSheet", pins.get(second));
                });
                assertPlaying(scenario, 2000);
                main(() -> dialogView(R.id.btn_report_drop).performClick());
                main(() -> {
                    boolean found = false;
                    for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                        if (activity instanceof ReportUserActivity) {
                            assertEquals(second, activity.getIntent().getStringExtra("reported_post_id"));
                            activity.finish();
                            found = true;
                        }
                    }
                    assertTrue("Report must target the selected document", found);
                });
                scenario.onActivity(a -> call(a, "showDropCalloutSheet", ((Map<?, ?>) field(a, "voicePins")).get(other)));
                main(() -> {
                    assertEquals("A matching displayed email must not grant ownership", View.GONE, dialogView(R.id.btn_delete_drop).getVisibility());
                    dialogView(R.id.campus_sheet_close).performClick();
                });
                scenario.onActivity(a -> call(a, "showDropCalloutSheet", ((Map<?, ?>) field(a, "voicePins")).get(legacy)));
                main(() -> {
                    assertEquals("Unknown legacy ownership must not be guessed", View.GONE, dialogView(R.id.btn_delete_drop).getVisibility());
                    dialogView(R.id.campus_sheet_close).performClick();
                });
                scenario.onActivity(a -> call(a, "showDropCalloutSheet", ((Map<?, ?>) field(a, "voicePins")).get(first)));
                main(() -> dialogView(R.id.btn_delete_drop).performClick());
                scenario.onActivity(a -> {
                    Map<?, ?> pins = (Map<?, ?>) field(a, "voicePins");
                    assertFalse(pins.containsKey(first));
                    assertTrue("Deleting one same-title pin must leave the other", pins.containsKey(second));
                });
            }
        } finally {
            if (auth.getCurrentUser() != null) Tasks.await(auth.getCurrentUser().delete(), 10, TimeUnit.SECONDS);
            auth.signOut();
            testApp.delete();
            Tasks.await(db.enableNetwork(), 10, TimeUnit.SECONDS);
            firstClip.delete();
            secondClip.delete();
            main(() -> { });
        }
    }
}
