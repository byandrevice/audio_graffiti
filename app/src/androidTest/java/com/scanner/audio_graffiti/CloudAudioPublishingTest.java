package com.scanner.audio_graffiti;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.scanner.audio_graffiti.database.entity.VoiceMemo;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.ui.VoiceRecorderSheet;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.maplibre.android.maps.MapView;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** Local integration by default. Explicit live phases publish only generated tone fixtures, then clean them up. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class CloudAudioPublishingTest {
    private static Context context() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }
    private static void main(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }
    private static <T> T await(Task<T> task) throws Exception { return Tasks.await(task, 35, TimeUnit.SECONDS); }
    private static Object field(Object object, String name) {
        try { Field f = object.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(object); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private static void field(Object object, String name, Object value) {
        try { Field f = object.getClass().getDeclaredField(name); f.setAccessible(true); f.set(object, value); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private static void call(Object object, String name, Object... args) {
        try {
            for (Method m : object.getClass().getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                    m.setAccessible(true); m.invoke(object, args); return;
                }
            }
            throw new AssertionError(name);
        } catch (Exception e) { throw new AssertionError(e); }
    }
    private static void until(String message, BooleanSupplier check) {
        long deadline = SystemClock.elapsedRealtime() + 35000;
        while (SystemClock.elapsedRealtime() < deadline) {
            AtomicReference<Boolean> done = new AtomicReference<>(false);
            main(() -> done.set(check.getAsBoolean()));
            if (done.get()) return;
            SystemClock.sleep(40);
        }
        fail(message);
    }
    private static FirebaseApp app(boolean live) {
        FirebaseOptions options = live ? FirebaseApp.getInstance().getOptions() : new FirebaseOptions.Builder()
                .setProjectId("demo-audio-graffiti").setApplicationId("1:1234567890:android:0000000000000000")
                .setApiKey("A00000000000000000000000000000000000000").build();
        return FirebaseApp.initializeApp(context(), options, "audio-test-" + UUID.randomUUID());
    }
    private static FirebaseFirestore database(FirebaseApp app, boolean live) {
        FirebaseFirestore db = FirebaseFirestore.getInstance(app);
        if (!live) db.useEmulator("10.0.2.2", 8085);
        return db;
    }
    private static File tone(String name) throws Exception {
        // Two seconds of audible 440Hz PCM; generated data, never microphone content.
        int samples = 16000;
        ByteBuffer data = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN);
        data.put("RIFF".getBytes()).putInt(36 + samples * 2).put("WAVEfmt ".getBytes()).putInt(16);
        data.putShort((short) 1).putShort((short) 1).putInt(8000).putInt(16000).putShort((short) 2).putShort((short) 16);
        data.put("data".getBytes()).putInt(samples * 2);
        for (int n = 0; n < samples; n++) data.putShort((short) (6000 * Math.sin(n * 2 * Math.PI * 440 / 8000)));
        File file = new File(context().getFilesDir(), name + ".wav");
        Files.write(file.toPath(), data.array());
        return file;
    }
    private static VoiceMemo memo() {
        return new VoiceMemo(0, 28.60244, -81.20012, "UCF Campus", "", 2, false,
                "Task 06 verification", "verification@example.invalid", "ACTIVE", "", String.valueOf(System.currentTimeMillis()));
    }
    private static void deleteFixture(DocumentReference post) throws Exception {
        if (post != null) {
            await(post.delete());
        }
    }
    private static void playFile(File audio) throws Exception {
        CountDownLatch played = new CountDownLatch(1);
        AtomicReference<MediaPlayer> player = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        main(() -> {
            try {
                MediaPlayer p = new MediaPlayer(); player.set(p);
                p.setDataSource(audio.getAbsolutePath());
                p.setOnPreparedListener(mp -> { assertEquals(2000, mp.getDuration()); mp.start(); });
                p.setOnCompletionListener(mp -> played.countDown());
                p.setOnErrorListener((mp, what, extra) -> { error.set(new AssertionError("MediaPlayer " + what + "/" + extra)); played.countDown(); return true; });
                p.prepareAsync();
            } catch (Exception e) { error.set(e); played.countDown(); }
        });
        try { assertTrue("Downloaded tone must finish actual playback", played.await(10, TimeUnit.SECONDS)); assertNull(error.get()); }
        finally { main(() -> { if (player.get() != null) player.get().release(); }); }
    }

    @Test public void rejectedSaveRetainsDraftAndRetryUsesSameDocument() throws Exception {
        FirebaseApp app = app(false);
        FirebaseFirestore db = database(app, false);
        FirestoreHelper helper = new FirestoreHelper(db);
        File audio = tone("atomic-" + UUID.randomUUID());
        DocumentReference post = null;
        try {
            Task<DocumentReference> rejected = helper.publishVoiceMemo(audio, memo(), "reject-audio-test");
            try { await(rejected); fail("Fixture rules must reject this combined audio/metadata write"); } catch (java.util.concurrent.ExecutionException expected) { }
            DocumentReference rejectedPost = db.collection("voice_memos").document("reject-audio-test-" + audio.getName());
            assertFalse(await(rejectedPost.get(Source.SERVER)).exists());
            assertTrue("Failed publish retains the draft", audio.exists());
            post = await(helper.publishVoiceMemo(audio, memo(), "audio-test-owner"));
            assertEquals(post.getId(), await(helper.publishVoiceMemo(audio, memo(), "audio-test-owner")).getId());
            assertEquals(1, await(db.collection("voice_memos").whereEqualTo("owner_uid", "audio-test-owner").get(Source.SERVER)).size());
            File tooLarge = new File(context().getCacheDir(), "oversize-test.wav");
            try {
                try (java.io.RandomAccessFile out = new java.io.RandomAccessFile(tooLarge, "rw")) { out.setLength(700001); }
                try { await(helper.publishVoiceMemo(tooLarge, memo(), "audio-test-owner")); fail("Oversize recording must be rejected"); }
                catch (java.util.concurrent.ExecutionException expected) { }
            } finally { tooLarge.delete(); }
        } finally { deleteFixture(post); audio.delete(); await(db.terminate()); app.delete(); }
    }

    @Test public void postingFailureRetryAndRotationKeepOneConfirmedPin() throws Exception {
        FirebaseApp app = app(false);
        FirebaseFirestore db = database(app, false);
        FirebaseAuth auth = FirebaseAuth.getInstance(app); auth.useEmulator("10.0.2.2", 9095);
        await(auth.createUserWithEmailAndPassword("audio-" + UUID.randomUUID() + "@example.invalid", "Local-audio-only123!"));
        File audio = tone("rotation-audio-" + UUID.randomUUID());
        String id = auth.getCurrentUser().getUid() + "-" + audio.getName();
        String cachedName = "cloud_audio_" + Math.abs(CampusMapActivity.fileToBase64Audio(audio).hashCode()) + ".m4a";
        AtomicReference<CampusMapActivity> activity = new AtomicReference<>();
        AtomicReference<FirestoreHelper> helper = new AtomicReference<>(new FirestoreHelper(db) {
            @Override public Task<DocumentReference> publishVoiceMemo(File file, VoiceMemo memo, String uid) {
                return super.publishVoiceMemo(file, memo, "reject-audio-test");
            }
        });
        Application application = (Application) context().getApplicationContext();
        Application.ActivityLifecycleCallbacks callbacks = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPostCreated(Activity a, Bundle b) {
                if (a instanceof CampusMapActivity) {
                    activity.set((CampusMapActivity) a);
                    field(a, "mAuth", auth); field(a, "firestoreHelper", helper.get()); field(a, "isDevSimMode", true);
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
            CountDownLatch ready = new CountDownLatch(1);
            scenario.onActivity(a -> ((MapView) a.findViewById(R.id.maplibre_view)).getMapAsync(m -> m.getStyle(s -> ready.countDown())));
            assertTrue(ready.await(45, TimeUnit.SECONDS));
            scenario.onActivity(a -> {
                Bundle draft = new Bundle(); draft.putString("file", audio.getAbsolutePath()); draft.putLong("duration", 2);
                call(a, "openRecorder", null, null, draft);
                ((VoiceRecorderSheet) field(a, "recorderSheet")).findViewById(R.id.btn_send_recording).performClick();
            });
            until("Failure must retain the review and offer retry", () -> {
                VoiceRecorderSheet sheet = (VoiceRecorderSheet) field(activity.get(), "recorderSheet");
                return sheet.isShowing() && sheet.findViewById(R.id.btn_send_recording).isEnabled()
                        && ((TextView) sheet.findViewById(R.id.recorder_message)).getText().toString().contains("Could not publish");
            });
            assertTrue(audio.exists());
            helper.set(new FirestoreHelper(db));
            await(db.disableNetwork());
            scenario.onActivity(a -> {
                field(a, "firestoreHelper", helper.get());
                VoiceRecorderSheet sheet = (VoiceRecorderSheet) field(a, "recorderSheet");
                sheet.findViewById(R.id.btn_send_recording).performClick();
                assertFalse(sheet.findViewById(R.id.btn_send_recording).isEnabled());
                sheet.findViewById(R.id.btn_send_recording).performClick();
            });
            scenario.recreate();
            until("Rotation must restore the same pending draft", () -> {
                VoiceRecorderSheet sheet = (VoiceRecorderSheet) field(activity.get(), "recorderSheet");
                return sheet != null && sheet.isShowing() && !sheet.findViewById(R.id.btn_send_recording).isEnabled();
            });
            assertTrue(audio.exists());
            until("Rotated map listener must be ready", () -> field(activity.get(), "voiceMemosRealtimeRegistration") != null);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            await(db.enableNetwork());
            await(db.collection("voice_memos").document(id).get(Source.SERVER));
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            until("Only a confirmed publish may dismiss review", () -> !((VoiceRecorderSheet) field(activity.get(), "recorderSheet")).isShowing());
            assertFalse("Confirmed publish can release the private draft", audio.exists());
            assertTrue(await(db.collection("voice_memos").document(id).get(Source.SERVER)).exists());
            assertEquals(1, await(db.collection("voice_memos").whereEqualTo("owner_uid", auth.getCurrentUser().getUid()).get(Source.SERVER)).size());
            until("Acknowledged pin must appear after rotation", () -> ((Map<?, ?>) field(activity.get(), "voicePins")).containsKey(id));
            scenario.onActivity(a -> {
                call(a, "showDropCalloutSheet", ((Map<?, ?>) field(a, "voicePins")).get(id));
                for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                    View play = root.findViewById(R.id.btn_play_drop);
                    if (play != null) { play.performClick(); break; }
                }
            });
            until("Pin must play the downloaded audio", () -> {
                MediaPlayer p = (MediaPlayer) field(activity.get(), "dropPlayer");
                return p != null && p.isPlaying() && p.getDuration() == 2000;
            });
        } finally {
            application.unregisterActivityLifecycleCallbacks(callbacks);
            await(db.enableNetwork());
            deleteFixture(db.collection("voice_memos").document(id));
            audio.delete(); new File(context().getCacheDir(), cachedName).delete();
            await(auth.getCurrentUser().delete()); await(db.terminate()); app.delete();
        }
    }

    /** Explicit phases allow a genuinely separate installation to download after the publisher is stopped. */
    @Test public void liveCloudAudioPhase() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments();
        String phase = args.getString("audioPhase");
        String fixture = args.getString("audioFixture");
        assumeTrue("Run explicitly with generated fixture ID and publish/read/cleanup phase", phase != null && fixture != null);
        assertTrue(fixture.matches("task06-[a-zA-Z0-9-]+"));
        FirebaseApp app = app(true);
        FirebaseFirestore db = database(app, true);
        FirestoreHelper helper = new FirestoreHelper(db);
        String owner = "task06-verification";
        DocumentReference post = db.collection("voice_memos").document(owner + "-" + fixture + ".wav");
        File source = new File(context().getFilesDir(), fixture + ".wav");
        try {
            if ("publish".equals(phase)) {
                assertFalse("Do not overwrite an existing fixture", await(post.get(Source.SERVER)).exists());
                source = tone(fixture);
                assertEquals(post.getId(), await(helper.publishVoiceMemo(source, memo(), owner)).getId());
                assertTrue(source.delete());
                assertTrue(await(post.get(Source.SERVER)).exists());
            } else if ("read".equals(phase)) {
                assertFalse("Reader must not have the publisher's local recording", source.exists());
                String shared = await(post.get(Source.SERVER)).getString("audio_file_url");
                assertTrue("Preserve Bao's interoperable cloud audio format", shared.startsWith("data:audio/m4a;base64,"));
                new File(context().getCacheDir(), "cloud_audio_" + Math.abs(shared.hashCode()) + ".m4a").delete();
                File downloaded = await(helper.getVoiceMemoAudio(context(), shared));
                assertTrue(downloaded.length() > 0);
                playFile(downloaded);
                downloaded.delete();
            } else if ("cleanup".equals(phase)) {
                deleteFixture(post);
                assertFalse(await(post.get(Source.SERVER)).exists());
                } else fail("Unknown phase " + phase);
        } finally { source.delete(); await(db.terminate()); app.delete(); }
    }
}
