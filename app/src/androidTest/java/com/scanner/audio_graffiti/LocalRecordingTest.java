package com.scanner.audio_graffiti;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.scanner.audio_graffiti.settings.SettingHelpActivity;
import com.scanner.audio_graffiti.ui.VoiceRecorderSheet;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** Real microphone capture and local callback only: no Firebase access or published posts. */
@RunWith(AndroidJUnit4.class)
public class LocalRecordingTest {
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

    private static void grantMicrophone() throws Exception {
        android.os.ParcelFileDescriptor command = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("pm grant com.scanner.audio_graffiti android.permission.RECORD_AUDIO");
        try (java.io.InputStream output = new android.os.ParcelFileDescriptor.AutoCloseInputStream(command)) {
            while (output.read() != -1) { }
        }
    }

    private static long duration(File file) throws Exception {
        MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        try {
            metadata.setDataSource(file.getAbsolutePath());
            return Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        } finally { metadata.release(); }
    }

    @Test public void stopReviewPostRetryAndCancelPreserveActualDuration() throws Exception {
        grantMicrophone();
        AtomicReference<VoiceRecorderSheet> sheet = new AtomicReference<>();
        AtomicReference<File> acceptedFile = new AtomicReference<>();
        AtomicLong acceptedSeconds = new AtomicLong();
        AtomicInteger attempts = new AtomicInteger();
        AtomicBoolean accept = new AtomicBoolean();
        AtomicReference<Bundle> draft = new AtomicReference<>();
        try (ActivityScenario<SettingHelpActivity> scenario = ActivityScenario.launch(SettingHelpActivity.class)) {
            try {
                scenario.onActivity(a -> {
                    VoiceRecorderSheet recorder = new VoiceRecorderSheet(a, null, (file, seconds) -> {
                        attempts.incrementAndGet();
                        acceptedFile.set(file);
                        acceptedSeconds.set(seconds);
                        return accept.get();
                    });
                    sheet.set(recorder);
                    recorder.show();
                    recorder.beginRecording();
                });
                SystemClock.sleep(1800);
                main(() -> {
                    sheet.get().findViewById(R.id.recorder_stop).performClick();
                    draft.set(sheet.get().saveDraftState());
                    assertNotNull(draft.get());
                    assertEquals(View.VISIBLE, sheet.get().findViewById(R.id.playback_review_container).getVisibility());
                    assertNull("Microphone must be released at Stop", field(sheet.get(), "recorder"));
                });
                File file = new File(draft.get().getString("file"));
                assertTrue(file.length() > 0);
                long seconds = draft.get().getLong("duration");
                assertTrue("Stored duration must describe the encoded recording", Math.abs(duration(file) - seconds * 1000) < 1100);
                SystemClock.sleep(1600); // Review time must not inflate the recording duration.
                main(() -> {
                    sheet.get().findViewById(R.id.recorder_play).performClick();
                    assertEquals("Pause", ((TextView) sheet.get().findViewById(R.id.recorder_play)).getText().toString());
                    sheet.get().findViewById(R.id.recorder_play).performClick();
                    assertEquals("Play recording", ((TextView) sheet.get().findViewById(R.id.recorder_play)).getText().toString());
                    sheet.get().findViewById(R.id.btn_send_recording).performClick();
                    assertTrue("Rejected handoff must keep the draft open", sheet.get().isShowing());
                    assertTrue(file.exists());
                    accept.set(true);
                    sheet.get().findViewById(R.id.btn_send_recording).performClick();
                    assertFalse(sheet.get().isShowing());
                });
                assertEquals(2, attempts.get());
                assertEquals(seconds, acceptedSeconds.get());
                assertEquals(file, acceptedFile.get());
                assertTrue("Accepted local handoff must retain its audio file", file.exists());
                assertTrue(file.delete()); // The test's receiver consumed it; nothing was uploaded.
                scenario.onActivity(a -> {
                    sheet.set(new VoiceRecorderSheet(a));
                    sheet.get().show();
                    sheet.get().beginRecording();
                });
                SystemClock.sleep(1500);
                AtomicReference<File> cancelled = new AtomicReference<>();
                main(() -> {
                    cancelled.set((File) field(sheet.get(), "output"));
                    sheet.get().findViewById(R.id.btn_cancel_recording).performClick();
                    assertNull(field(sheet.get(), "recorder"));
                    assertNull(field(sheet.get(), "player"));
                });
                assertFalse("Cancel must remove its private draft", cancelled.get().exists());
            } finally {
                main(() -> { if (sheet.get() != null) sheet.get().dismiss(); });
                if (acceptedFile.get() != null) acceptedFile.get().delete();
            }
        }
    }

    @Test public void oneMinuteCapStopsEncodedAudioEvenWhenUiIsBusy() throws Exception {
        grantMicrophone();
        AtomicReference<VoiceRecorderSheet> sheet = new AtomicReference<>();
        AtomicReference<Bundle> draft = new AtomicReference<>();
        try (ActivityScenario<SettingHelpActivity> scenario = ActivityScenario.launch(SettingHelpActivity.class)) {
            try {
                scenario.onActivity(a -> {
                    sheet.set(new VoiceRecorderSheet(a));
                    sheet.get().show();
                    sheet.get().beginRecording();
                });
                long started = (Long) field(sheet.get(), "started");
                SystemClock.sleep(Math.max(0, started + 58000 - SystemClock.elapsedRealtime()));
                // A brief main-thread stall must not extend the actual encoded file beyond the cap.
                main(() -> SystemClock.sleep(3500));
                main(() -> {
                    draft.set(sheet.get().saveDraftState());
                    assertNotNull(draft.get());
                    assertEquals(60, draft.get().getLong("duration"));
                    assertNull(field(sheet.get(), "recorder"));
                });
                File encoded = new File(draft.get().getString("file"));
                assertTrue("A full minute must fit the shared audio document", encoded.length() <= 700000);
                long encodedMs = duration(encoded);
                System.out.println("Minute fixture: " + encoded.length() + " raw bytes, " + encodedMs + " ms");
                assertTrue("Actual encoded duration must be <= 60.5s, got " + encodedMs, encodedMs >= 59000 && encodedMs <= 60500);
            } finally { main(() -> { if (sheet.get() != null) sheet.get().dismiss(); }); }
        }
    }

    @Test public void deniedMicrophoneShowsErrorAndCannotPost() {
        assumeTrue("Host must revoke microphone permission before this case", ContextCompat.checkSelfPermission(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED);
        AtomicReference<VoiceRecorderSheet> sheet = new AtomicReference<>();
        try (ActivityScenario<SettingHelpActivity> scenario = ActivityScenario.launch(SettingHelpActivity.class)) {
            try {
                scenario.onActivity(a -> {
                    sheet.set(new VoiceRecorderSheet(a));
                    sheet.get().show();
                    sheet.get().beginRecording();
                    assertEquals(a.getString(R.string.campus_recording_error), ((TextView) sheet.get().findViewById(R.id.recorder_title)).getText().toString());
                    assertEquals(View.GONE, sheet.get().findViewById(R.id.playback_review_container).getVisibility());
                    assertEquals("A failed capture must not offer an active Stop control", View.GONE, sheet.get().findViewById(R.id.recorder_stop).getVisibility());
                    assertNull(field(sheet.get(), "recorder"));
                    assertNull(field(sheet.get(), "output"));
                    assertNull(sheet.get().saveDraftState());
                });
            } finally { main(() -> { if (sheet.get() != null) sheet.get().dismiss(); }); }
        }
    }
}
