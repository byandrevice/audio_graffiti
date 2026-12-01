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

    /** Task 07/08: local Firestore only; no live posts, accounts or reply writes. */
    @Test public void mapSnapshotResumeAndColdLaunchKeepExactPins() throws Exception {
        new RotationStateTest().grantPermissions();
        FirebaseApp app = app(false);
        FirebaseFirestore db = database(app, false);
        FirestoreHelper helper = new FirestoreHelper(db);
        String prefix = "map-check-" + UUID.randomUUID();
        DocumentReference first = db.collection("voice_memos").document(prefix + "-a");
        DocumentReference second = db.collection("voice_memos").document(prefix + "-b");
        java.util.HashMap<String, Object> data = new java.util.HashMap<>();
        data.put("owner_uid", "map-test-owner");
        data.put("latitude", 28.60244); data.put("longitude", -81.20012);
        data.put("author_name", "Same map label"); data.put("author_email", "map@example.invalid");
        Application application = (Application) context().getApplicationContext();
        AtomicReference<CampusMapActivity> activity = new AtomicReference<>();
        Application.ActivityLifecycleCallbacks callbacks = new Application.ActivityLifecycleCallbacks() {
            public void onActivityPostCreated(Activity a, Bundle b) {
                if (a instanceof CampusMapActivity) {
                    activity.set((CampusMapActivity) a); field(a, "firestoreHelper", helper);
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
        try {
            await(first.set(data)); await(second.set(data));
            try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
                until("Both same-label pins must appear", () -> {
                    Map<?, ?> pins = (Map<?, ?>) field(activity.get(), "voicePins");
                    return pins.containsKey(first.getId()) && pins.containsKey(second.getId());
                });
                AtomicReference<Object> marker = new AtomicReference<>();
                scenario.onActivity(a -> marker.set(field(((Map<?, ?>) field(a, "voicePins")).get(second.getId()), "marker")));
                await(second.update("latitude", 28.603));
                until("Modified pin must reuse its marker", () -> {
                    Object pin = ((Map<?, ?>) field(activity.get(), "voicePins")).get(second.getId());
                    return field(pin, "marker") == marker.get()
                            && ((org.maplibre.android.annotations.Marker) field(pin, "marker")).getPosition().getLatitude() == 28.603;
                });
                scenario.onActivity(a -> {
                    call(a, "stopGpsUpdates");
                    android.location.Location fix = new android.location.Location("gps");
                    fix.setLatitude(28.60244); fix.setLongitude(-81.20012); fix.setAccuracy(5);
                    fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
                    Object map = field(a, "mapLibreMap");
                    field(a, "mapLibreMap", null); // A GPS fix may arrive before map initialization.
                    try { call(a, "acceptPhysicalLocation", fix); }
                    finally { field(a, "mapLibreMap", map); }
                    org.maplibre.android.geometry.LatLng actual = (org.maplibre.android.geometry.LatLng) field(a, "currentSimulatedTarget");
                    assertEquals(fix.getLatitude(), actual.getLatitude(), 0.000001);
                    assertEquals(fix.getLongitude(), actual.getLongitude(), 0.000001);
                    Object pin = ((Map<?, ?>) field(a, "voicePins")).get(second.getId());
                    assertFalse("The updated pin is over 50m away", pinAccess(a, pin));
                    fix.setLatitude(28.603);
                    fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
                    call(a, "acceptPhysicalLocation", fix);
                    assertTrue("Fresh nearby position unlocks", pinAccess(a, pin));
                    Object position = field(a, "currentSimulatedTarget");
                    call(a, "moveCameraTo", new org.maplibre.android.geometry.LatLng(28.608, -81.192), "Stadium");
                    assertEquals("Landmark navigation must not move the physical posting position", position, field(a, "currentSimulatedTarget"));
                    field(a, "lastPhysicalLocation", null);
                    assertNotNull("Missing fix must explain why posting/unlocking is unavailable", locationProblem(a));
                    call(a, "acceptPhysicalLocation", fix);
                });
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
                main(() -> assertFalse((Boolean) field(activity.get(), "gpsUpdatesStarted")));
                await(first.delete());
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
                until("Deleted-while-away pin must disappear, remaining pin must survive", () -> {
                    Map<?, ?> pins = (Map<?, ?>) field(activity.get(), "voicePins");
                    return !pins.containsKey(first.getId()) && pins.containsKey(second.getId());
                });
                scenario.onActivity(a -> assertTrue("GPS must restart after returning", (Boolean) field(a, "gpsUpdatesStarted")));
                scenario.recreate();
                until("Rotation must restore saved server pins and location marker", () -> ((Map<?, ?>) field(activity.get(), "voicePins")).containsKey(second.getId())
                        && field(activity.get(), "userLocationMarker") != null);
            }
            try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
                until("A fresh map must reload the saved post", () -> {
                    Map<?, ?> pins = (Map<?, ?>) field(activity.get(), "voicePins");
                    return pins.containsKey(second.getId()) && !pins.containsKey(first.getId());
                });
                RotationStateTest.screenshot("task07-map-final");
            }
        } finally {
            application.unregisterActivityLifecycleCallbacks(callbacks);
            deleteFixture(first); deleteFixture(second); await(db.terminate()); app.delete();
        }
    }

    private static boolean pinAccess(CampusMapActivity a, Object pin) {
        try {
            Method method = CampusMapActivity.class.getDeclaredMethod("requireDropLocation", org.maplibre.android.geometry.LatLng.class, boolean.class);
            method.setAccessible(true);
            return (Boolean) method.invoke(a, ((org.maplibre.android.annotations.Marker) field(pin, "marker")).getPosition(), false);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private static String locationProblem(CampusMapActivity a) {
        try {
            Method method = CampusMapActivity.class.getDeclaredMethod("locationProblem");
            method.setAccessible(true); return (String) method.invoke(a);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    /** Host revokes both location permissions before this test and restores them afterward. No writes. */
    @Test public void deniedLocationExplainsLockedControlsAndSurvivesRelaunch() throws Exception {
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,
                androidx.core.content.ContextCompat.checkSelfPermission(context(), android.Manifest.permission.ACCESS_FINE_LOCATION));
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,
                androidx.core.content.ContextCompat.checkSelfPermission(context(), android.Manifest.permission.ACCESS_COARSE_LOCATION));
        AtomicReference<CampusMapActivity> activity = new AtomicReference<>();
        try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
            scenario.onActivity(activity::set);
            CountDownLatch ready = new CountDownLatch(1);
            scenario.onActivity(a -> ((MapView) a.findViewById(R.id.maplibre_view)).getMapAsync(m -> m.getStyle(style -> ready.countDown())));
            assertTrue("Map must remain usable with denied location", ready.await(45, TimeUnit.SECONDS));
            scenario.onActivity(a -> {
                assertTrue(locationProblem(a).contains("Allow precise location"));
                assertFalse("Denied permission must not start GPS", (Boolean) field(a, "gpsUpdatesStarted"));
                a.findViewById(R.id.btn_my_location).performClick();
                call(a, "addOrUpdateVoicePin", "denied-location-check", new org.maplibre.android.geometry.LatLng(28.60244, -81.20012),
                        "Permission check", "Generated local marker", "Permission check", "permission@example.invalid", null, 2L, System.currentTimeMillis());
                Object pin = ((Map<?, ?>) field(a, "voicePins")).get("denied-location-check");
                call(a, "showDropCalloutSheet", pin);
                View root = null;
                for (View candidate : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                    if (candidate.findViewById(R.id.campus_sheet_description) != null) root = candidate;
                }
                assertNotNull(root);
                assertTrue(((TextView) root.findViewById(R.id.campus_sheet_description)).getText().toString().contains("Allow precise location"));
                root.findViewById(R.id.btn_play_drop).performClick();
                assertNull("Denied location must not start nearby audio", field(a, "dropPlayer"));
                root.findViewById(R.id.btn_reply_drop).performClick();
                assertNull("Denied location must not open a reply recorder", field(a, "recorderSheet"));
            });
        }
        try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
            scenario.onActivity(a -> {
                assertTrue(locationProblem(a).contains("Allow precise location"));
                assertFalse((Boolean) field(a, "gpsUpdatesStarted"));
            });
        }
    }

    @Test public void locationFixRequiresFreshAccurateCoordinates() {
        assertFalse(CampusMapActivity.isUsableLocation(null));
        android.location.Location fix = new android.location.Location("gps");
        fix.setLatitude(28.60244); fix.setLongitude(-81.20012);
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        assertFalse("Unknown accuracy", CampusMapActivity.isUsableLocation(fix));
        fix.setAccuracy(51); assertFalse("Imprecise", CampusMapActivity.isUsableLocation(fix));
        fix.setAccuracy(5); assertTrue(CampusMapActivity.isUsableLocation(fix));
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() - 121_000_000_000L);
        assertFalse("Stale", CampusMapActivity.isUsableLocation(fix));
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() + 10_000_000_000L);
        assertFalse("Future timestamp", CampusMapActivity.isUsableLocation(fix));
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        fix.setAccuracy(Float.NaN); assertFalse(CampusMapActivity.isUsableLocation(fix));
        fix.setAccuracy(5); fix.setLatitude(Double.NaN); assertFalse(CampusMapActivity.isUsableLocation(fix));
    }

    private static View dialogControl(int id) {
        java.util.List<View> roots = android.view.inspector.WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            View view = roots.get(i).findViewById(id);
            if (view != null && view.isShown()) return view;
        }
        throw new AssertionError("Missing dialog control " + id);
    }

    @Test public void sharedPlaybackAndOwnDeletionPersistAcrossClientsAndRelaunch() throws Exception {
        new RotationStateTest().grantPermissions();
        FirebaseApp app = app(false), readerApp = app(false);
        FirebaseFirestore db = database(app, false), reader = database(readerApp, false);
        FirebaseAuth auth = FirebaseAuth.getInstance(app); auth.useEmulator("10.0.2.2", 9095);
        await(auth.createUserWithEmailAndPassword("delete-" + UUID.randomUUID() + "@example.invalid", "Local-delete-only123!"));
        FirestoreHelper helper = new FirestoreHelper(db);
        File tone = tone("delete-" + UUID.randomUUID());
        DocumentReference post = await(helper.publishVoiceMemo(tone, memo(), auth.getCurrentUser().getUid()));
        tone.delete();
        AtomicReference<CampusMapActivity> activity = new AtomicReference<>();
        Application application = (Application) context().getApplicationContext();
        Application.ActivityLifecycleCallbacks callbacks = new Application.ActivityLifecycleCallbacks() {
            public void onActivityPostCreated(Activity a, Bundle b) {
                if (a instanceof CampusMapActivity) {
                    activity.set((CampusMapActivity) a); field(a, "mAuth", auth); field(a, "firestoreHelper", helper);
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
        try {
            String shared = await(reader.collection("voice_memos").document(post.getId()).get(Source.SERVER)).getString("audio_file_url");
            File cached = new File(context().getCacheDir(), "cloud_audio_" + Math.abs(shared.hashCode()) + ".m4a");
            cached.delete();
            File downloaded = await(new FirestoreHelper(reader).getVoiceMemoAudio(context(), shared));
            playFile(downloaded); downloaded.delete();
            try { await(helper.deleteOwnVoiceMemo(post.getId(), "different-owner", "verification@example.invalid")); fail("A matching label/email must not override a different owner UID"); }
            catch (java.util.concurrent.ExecutionException expected) { }
            assertTrue(await(post.get(Source.SERVER)).exists());
            try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
                until("Saved pin must appear", () -> ((Map<?, ?>) field(activity.get(), "voicePins")).containsKey(post.getId()));
                scenario.onActivity(a -> {
                    call(a, "showDropCalloutSheet", ((Map<?, ?>) field(a, "voicePins")).get(post.getId()));
                    assertEquals(View.VISIBLE, dialogControl(R.id.btn_delete_drop).getVisibility());
                    dialogControl(R.id.btn_delete_drop).performClick();
                    dialogControl(android.R.id.button2).performClick(); // Cancel keeps the actual post.
                });
                assertTrue(await(post.get(Source.SERVER)).exists());
                scenario.onActivity(a -> {
                    field(a, "firestoreHelper", new FirestoreHelper(db) {
                        @Override public Task<Void> deleteOwnVoiceMemo(String id, String uid, String email) {
                            return Tasks.forException(new java.io.IOException("Generated delete failure"));
                        }
                    });
                    dialogControl(R.id.btn_delete_drop).performClick();
                    dialogControl(android.R.id.button1).performClick();
                });
                until("Failed delete must keep its pin and restore retry", () -> ((Map<?, ?>) field(activity.get(), "voicePins")).containsKey(post.getId())
                        && dialogControl(R.id.btn_delete_drop).isEnabled());
                assertTrue(await(post.get(Source.SERVER)).exists());
                scenario.onActivity(a -> {
                    field(a, "firestoreHelper", helper);
                    dialogControl(R.id.btn_delete_drop).performClick();
                    dialogControl(android.R.id.button1).performClick();
                });
                until("Confirmed delete must remove exactly this pin", () -> !((Map<?, ?>) field(activity.get(), "voicePins")).containsKey(post.getId()));
                assertFalse(await(reader.collection("voice_memos").document(post.getId()).get(Source.SERVER)).exists());
            }
            try (ActivityScenario<CampusMapActivity> scenario = ActivityScenario.launch(CampusMapActivity.class)) {
                until("Fresh map listener must be active", () -> field(activity.get(), "voiceMemosRealtimeRegistration") != null);
                assertFalse(await(db.collection("voice_memos").document(post.getId()).get(Source.SERVER)).exists());
                scenario.onActivity(a -> assertFalse(((Map<?, ?>) field(a, "voicePins")).containsKey(post.getId())));
            }
        } finally {
            application.unregisterActivityLifecycleCallbacks(callbacks);
            deleteFixture(post); tone.delete();
            await(auth.getCurrentUser().delete()); await(db.terminate()); await(reader.terminate()); app.delete(); readerApp.delete();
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
            } else if ("absent".equals(phase)) {
                assertFalse("Deletion must be visible to the other installation", await(post.get(Source.SERVER)).exists());
            } else if ("cleanup".equals(phase)) {
                await(helper.deleteOwnVoiceMemo(post.getId(), owner, null));
                assertFalse(await(post.get(Source.SERVER)).exists());
                } else fail("Unknown phase " + phase);
        } finally { source.delete(); await(db.terminate()); app.delete(); }
    }
}
