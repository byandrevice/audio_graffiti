package com.scanner.audio_graffiti;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.HashSet;
import java.util.Set;
import com.google.firebase.firestore.MetadataChanges;
import android.Manifest;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.scanner.audio_graffiti.database.entity.VoiceMemo;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;
import com.scanner.audio_graffiti.repository.BlockRepository;
import com.scanner.audio_graffiti.repository.VoiceDropRepository;
import com.scanner.audio_graffiti.ui.CampusMapPanel;
import com.scanner.audio_graffiti.ui.RecordingWaveformView;
import com.scanner.audio_graffiti.ui.ThemeUtils;
import com.scanner.audio_graffiti.ui.VoiceCommentsSheet;
import com.scanner.audio_graffiti.ui.VoiceRecorderSheet;

import org.maplibre.android.MapLibre;
import org.maplibre.android.annotations.Icon;
import org.maplibre.android.annotations.IconFactory;
import org.maplibre.android.annotations.Marker;
import org.maplibre.android.annotations.MarkerOptions;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.OnMapReadyCallback;
import org.maplibre.android.maps.Style;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Main Campus Map Activity using MapLibre Native SDK (Free 60fps Vector Maps for UCF Campus).
 * Centers on UCF Main Campus (28.6024° N, 81.2001° W) with real-time Firebase addSnapshotListener voice drop markers, Cloud Base64 Audio Sync, UCF building name badges, likes persistence, 50m Geofenced Unlocking, and Owner Exemption.
 */
public final class CampusMapActivity extends AppCompatActivity implements OnMapReadyCallback {

    private static final String TAG = "CampusMapActivity";

    // Exact GPS Coordinates for 22 Major UCF Main Campus Buildings
    private static final LatLng UCF_STUDENT_UNION = new LatLng(28.60244, -81.20012);
    private static final LatLng UCF_LIBRARY = new LatLng(28.60010, -81.20145);
    private static final LatLng UCF_MEMORY_MALL = new LatLng(28.60450, -81.19850);
    private static final LatLng UCF_PEGASUS_CIRCLE = new LatLng(28.59950, -81.20230);
    private static final LatLng UCF_ENGINEERING_1 = new LatLng(28.60130, -81.19820);
    private static final LatLng UCF_ENGINEERING_2 = new LatLng(28.60190, -81.19730);
    private static final LatLng UCF_ARENA = new LatLng(28.60720, -81.19700);
    private static final LatLng UCF_L3HARRIS = new LatLng(28.60230, -81.19650);
    private static final LatLng UCF_CB1 = new LatLng(28.60110, -81.19960);
    private static final LatLng UCF_CB2 = new LatLng(28.60160, -81.19900);
    private static final LatLng UCF_MATH_SCI = new LatLng(28.60040, -81.19980);
    private static final LatLng UCF_CHEMISTRY = new LatLng(28.59980, -81.19900);
    private static final LatLng UCF_BIOLOGY = new LatLng(28.59900, -81.19950);
    private static final LatLng UCF_VISUAL_ARTS = new LatLng(28.60290, -81.20180);
    private static final LatLng UCF_MUSIC_HALL = new LatLng(28.60330, -81.20240);
    private static final LatLng UCF_BUSINESS_1 = new LatLng(28.60380, -81.19980);
    private static final LatLng UCF_BUSINESS_2 = new LatLng(28.60420, -81.19920);
    private static final LatLng UCF_RWC = new LatLng(28.59600, -81.20050);
    private static final LatLng UCF_STADIUM = new LatLng(28.60800, -81.19250);
    private static final LatLng UCF_HEALTH_CENTER = new LatLng(28.60200, -81.20200);
    private static final LatLng UCF_SRC = new LatLng(28.60080, -81.20080);
    private static final LatLng UCF_TREVOR_COLBOURN = new LatLng(28.60400, -81.20100);

    private MapView mapView;
    private MapLibreMap mapLibreMap;
    private CampusMapPanel fallbackCampusMapPanel;
    private VoiceRecorderSheet recorderSheet;
    private MediaPlayer dropPlayer;
    private FirestoreHelper firestoreHelper;
    private FirebaseAuth mAuth;
    private Icon customVoicePinIcon;
    private Icon emptyTransparentIcon;
    private ListenerRegistration voiceMemosRealtimeRegistration;

    private LocationManager locationManager;
    private LocationListener locationListener;
    private Marker userLocationMarker;
    private Location lastPhysicalLocation;
    private boolean gpsUpdatesStarted;
    private boolean mapResumed;
    private static final long MAX_LOCATION_AGE_NANOS = 120_000_000_000L;
    private static final float MAX_LOCATION_ACCURACY_METERS = 50f;
    private final Set<String> cloudPinIds = new HashSet<>();
    private int mapListenerGeneration;

    private final Handler waveformHandler = new Handler(Looper.getMainLooper());
    private Runnable waveformRunnable;

    private boolean isAutoWalking = false;
    private final Handler autoWalkHandler = new Handler(Looper.getMainLooper());
    private Runnable autoWalkRunnable;

    private LatLng currentSimulatedTarget = UCF_STUDENT_UNION;
    private boolean isDevSimMode = false;
    private final Map<String, String> pinAudioPaths = new HashMap<>();
    private final Map<String, Icon> buildingIconCache = new HashMap<>();
    private final Map<String, Marker> buildingMarkerObjects = new HashMap<>();
    private final Map<String, LatLng> ucfBuildingCoordinatesMap = new HashMap<>();
    private final Map<String, VoicePin> voicePins = new HashMap<>();

    private String recordingReplyTo;
    private String recordingParentId;
    private VoicePublishViewModel voicePublisher;

    public static class VoicePin {
        public final String id;
        public final Marker marker;
        public final LatLng position;
        public final String authorEmail;
        public final String authorName;
        public String ownerUid;
        public String audioUrl;
        public long durationSeconds;
        public long createdAtMs;

        public VoicePin(String id, Marker marker, LatLng position, String authorName, String authorEmail, String audioUrl, long durationSeconds, long createdAtMs) {
            this.id = id;
            this.marker = marker;
            this.position = position;
            this.authorName = authorName;
            this.authorEmail = authorEmail;
            this.audioUrl = audioUrl;
            this.durationSeconds = durationSeconds;
            this.createdAtMs = createdAtMs;
        }
    }

    public static String fileToBase64Audio(File audioFile) {
        if (audioFile == null || !audioFile.exists()) return "";
        try {
            FileInputStream fis = new FileInputStream(audioFile);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                baos.write(buffer, 0, bytesRead);
            }
            fis.close();
            byte[] audioBytes = baos.toByteArray();
            return "data:audio/m4a;base64," + Base64.encodeToString(audioBytes, Base64.NO_WRAP);
        } catch (Exception e) {
            Log.e(TAG, "Error encoding audio to Base64", e);
            return "";
        }
    }

    public static File base64AudioToFile(Context context, String base64Audio) {
        if (TextUtils.isEmpty(base64Audio) || context == null) return null;
        try {
            String cleanData = base64Audio;
            if (cleanData.contains(",")) {
                cleanData = cleanData.substring(cleanData.indexOf(",") + 1);
            }
            byte[] audioBytes = Base64.decode(cleanData, Base64.DEFAULT);
            File tempAudioFile = new File(context.getCacheDir(), "cloud_audio_" + Math.abs(base64Audio.hashCode()) + ".m4a");
            FileOutputStream fos = new FileOutputStream(tempAudioFile);
            fos.write(audioBytes);
            fos.flush();
            fos.close();
            return tempAudioFile;
        } catch (Exception e) {
            Log.e(TAG, "Error decoding Base64 audio to file", e);
            return null;
        }
    }

    // Combined Microphone & Location Permission Launcher
    private final ActivityResultLauncher<String[]> appPermissionsLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                Boolean micGranted = result.getOrDefault(Manifest.permission.RECORD_AUDIO, false);
                Boolean locationGranted = result.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false);

                if (Boolean.TRUE.equals(micGranted) && Boolean.TRUE.equals(locationGranted)) {
                    Toast.makeText(this, "Microphone and Location permissions enabled!", Toast.LENGTH_SHORT).show();
                    startGpsUpdates();
                } else if (Boolean.TRUE.equals(locationGranted)) {
                    Toast.makeText(this, "Location permission enabled.", Toast.LENGTH_SHORT).show();
                    startGpsUpdates();
                }
            });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        // Restore map camera & target position if activity was recreated
        if (state != null) {
            double lat = state.getDouble("campus_lat", UCF_STUDENT_UNION.getLatitude());
            double lng = state.getDouble("campus_lng", UCF_STUDENT_UNION.getLongitude());
            currentSimulatedTarget = new LatLng(lat, lng);
            isDevSimMode = state.getBoolean("campus_dev_sim", false);
            lastPhysicalLocation = state.getParcelable("campus_physical_location");
            recordingReplyTo = state.getString("recorder_reply_to", null);
            recordingParentId = state.getString("recorder_parent_id", null);
        }

        // Initialize MapLibre BEFORE layout inflation
        MapLibre.getInstance(this);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);

        ThemeUtils.applyTheme(this);

        mAuth = FirebaseAuth.getInstance();
        firestoreHelper = new FirestoreHelper();
        voicePublisher = new ViewModelProvider(this).get(VoicePublishViewModel.class);
        voicePublisher.getState().observe(this, this::renderPublishingState);

        View root = findViewById(R.id.main);
        int gutter = getResources().getDimensionPixelSize(R.dimen.campus_gutter);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(gutter + bars.left, bars.top, gutter + bars.right, bars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);

        // Prompt user for Microphone and Location permissions
        checkAndRequestAppPermissions();
        loadUserAvatarHeader();
        initBuildingSearchMap();
        setupRealGpsLocationTracking();

        // Initialize MapLibre MapView
        mapView = findViewById(R.id.maplibre_view);
        if (mapView != null) {
            mapView.onCreate(state);
            mapView.getMapAsync(this);
        } else {
            fallbackCampusMapPanel = findViewById(R.id.campus_map);
            if (fallbackCampusMapPanel != null) {
                fallbackCampusMapPanel.setVisibility(View.VISIBLE);
            }
        }

        // Settings Button -> Opens Settings Activity
        View settingsButton = findViewById(R.id.btn_settings);
        if (settingsButton != null) {
            settingsButton.setOnClickListener(v -> {
                Intent intent = new Intent(CampusMapActivity.this, SettingsActivity.class);
                startActivity(intent);
            });
        }

        // Search Input Handling -> Performs Real-Time Campus & Voice Drop Search!
        EditText searchInput = findViewById(R.id.search_input);
        if (searchInput != null) {
            searchInput.setOnEditorActionListener((v, actionId, event) -> {
                String query = searchInput.getText().toString().trim();
                if (!query.isEmpty()) {
                    performCampusSearch(query);
                }
                return true;
            });
        }

        // Campus Landmark Quick Filter Chips
        setupLandmarkChips();

        // Developer Simulation Mode FAB -> Opens Developer Controls Dialog
        View btnDevSim = findViewById(R.id.btn_dev_sim);
        if (btnDevSim != null) {
            btnDevSim.setOnClickListener(v -> showDevSimControlDialog());
        }

        // My Location Recenter FAB
        View btnMyLocation = findViewById(R.id.btn_my_location);
        if (btnMyLocation != null) {
            btnMyLocation.setOnClickListener(v -> {
                if (!requireUsableLocation()) return;
                if (mapLibreMap != null) {
                    mapLibreMap.animateCamera(CameraUpdateFactory.newCameraPosition(
                            new CameraPosition.Builder()
                                    .target(currentSimulatedTarget)
                                    .zoom(16.0)
                                    .build()));
                    Toast.makeText(CampusMapActivity.this, "Re-centered on your location", Toast.LENGTH_SHORT).show();
                }
            });
        }

        // Record Microphone Button -> Opens Recorder Sheet (campus_recorder_sheet.xml)
        View recordBtn = findViewById(R.id.campus_record);
        if (recordBtn != null) {
            recordBtn.setOnClickListener(view -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    startRecording(null, null);
                } else {
                    checkAndRequestAppPermissions();
                }
            });
        }

        if (state != null) {
            Bundle recorderDraft = state.getBundle("recorder_draft");
            if (recorderDraft != null) {
                openRecorder(recordingReplyTo, recordingParentId, recorderDraft);
            }
        }
    }

    private void updateLiveUserMarker(LatLng latLng) {
        if (latLng == null) return;
        currentSimulatedTarget = latLng;
        if (mapLibreMap == null) return;

        if (userLocationMarker == null) {
            userLocationMarker = mapLibreMap.addMarker(new MarkerOptions()
                    .position(latLng)
                    .title("📍 You are here")
                    .setSnippet("Current Location"));
        } else {
            userLocationMarker.setPosition(latLng);
        }
    }

    private void initBuildingSearchMap() {
        ucfBuildingCoordinatesMap.put("student union", UCF_STUDENT_UNION);
        ucfBuildingCoordinatesMap.put("union", UCF_STUDENT_UNION);
        ucfBuildingCoordinatesMap.put("library", UCF_LIBRARY);
        ucfBuildingCoordinatesMap.put("hitt library", UCF_LIBRARY);
        ucfBuildingCoordinatesMap.put("memory mall", UCF_MEMORY_MALL);
        ucfBuildingCoordinatesMap.put("mall", UCF_MEMORY_MALL);
        ucfBuildingCoordinatesMap.put("pegasus", UCF_PEGASUS_CIRCLE);
        ucfBuildingCoordinatesMap.put("millican", UCF_PEGASUS_CIRCLE);
        ucfBuildingCoordinatesMap.put("engineering", UCF_ENGINEERING_1);
        ucfBuildingCoordinatesMap.put("eng", UCF_ENGINEERING_1);
        ucfBuildingCoordinatesMap.put("l3harris", UCF_L3HARRIS);
        ucfBuildingCoordinatesMap.put("cb1", UCF_CB1);
        ucfBuildingCoordinatesMap.put("cb2", UCF_CB2);
        ucfBuildingCoordinatesMap.put("classroom", UCF_CB1);
        ucfBuildingCoordinatesMap.put("math", UCF_MATH_SCI);
        ucfBuildingCoordinatesMap.put("msb", UCF_MATH_SCI);
        ucfBuildingCoordinatesMap.put("chemistry", UCF_CHEMISTRY);
        ucfBuildingCoordinatesMap.put("chem", UCF_CHEMISTRY);
        ucfBuildingCoordinatesMap.put("biology", UCF_BIOLOGY);
        ucfBuildingCoordinatesMap.put("visual arts", UCF_VISUAL_ARTS);
        ucfBuildingCoordinatesMap.put("vab", UCF_VISUAL_ARTS);
        ucfBuildingCoordinatesMap.put("music", UCF_MUSIC_HALL);
        ucfBuildingCoordinatesMap.put("business", UCF_BUSINESS_1);
        ucfBuildingCoordinatesMap.put("ba1", UCF_BUSINESS_1);
        ucfBuildingCoordinatesMap.put("ba2", UCF_BUSINESS_2);
        ucfBuildingCoordinatesMap.put("arena", UCF_ARENA);
        ucfBuildingCoordinatesMap.put("addition financial", UCF_ARENA);
        ucfBuildingCoordinatesMap.put("health", UCF_HEALTH_CENTER);
        ucfBuildingCoordinatesMap.put("src", UCF_SRC);
        ucfBuildingCoordinatesMap.put("colbourn", UCF_TREVOR_COLBOURN);
        ucfBuildingCoordinatesMap.put("tch", UCF_TREVOR_COLBOURN);
        ucfBuildingCoordinatesMap.put("rwc", UCF_RWC);
        ucfBuildingCoordinatesMap.put("gym", UCF_RWC);
        ucfBuildingCoordinatesMap.put("recreation", UCF_RWC);
        ucfBuildingCoordinatesMap.put("stadium", UCF_STADIUM);
        ucfBuildingCoordinatesMap.put("fnb", UCF_STADIUM);
    }

    private void performCampusSearch(String query) {
        if (TextUtils.isEmpty(query) || mapLibreMap == null) return;

        String lowerQuery = query.toLowerCase().trim();

        // 1. Search Voice Drop Pins & Student Handles
        for (VoicePin pin : voicePins.values()) {
            String title = pin.marker.getTitle();
            String snippet = pin.marker.getSnippet();

            if (title != null) {
                if (title.toLowerCase(Locale.US).contains(lowerQuery) || (snippet != null && snippet.toLowerCase(Locale.US).contains(lowerQuery))) {
                    mapLibreMap.animateCamera(CameraUpdateFactory.newCameraPosition(
                            new CameraPosition.Builder()
                                    .target(pin.marker.getPosition())
                                    .zoom(16.5)
                                    .build()));

                    Toast.makeText(this, "🔍 Found matching voice drop: " + title, Toast.LENGTH_LONG).show();

                    showDropCalloutSheet(pin);
                    return;
                }
            }
        }

        // 2. Search UCF Buildings & Landmarks
        for (Map.Entry<String, LatLng> entry : ucfBuildingCoordinatesMap.entrySet()) {
            if (entry.getKey().contains(lowerQuery) || lowerQuery.contains(entry.getKey())) {
                moveCameraTo(entry.getValue(), entry.getKey().toUpperCase(Locale.US));
                Toast.makeText(this, "🏛️ Centered on UCF Campus Landmark: " + entry.getKey().toUpperCase(Locale.US), Toast.LENGTH_SHORT).show();
                return;
            }
        }

        Toast.makeText(this, "🔍 No campus building or voice drop found matching '" + query + "'", Toast.LENGTH_SHORT).show();
    }

    private void showDevSimControlDialog() {
        final String[] options = {
            isDevSimMode ? "🔴 Disable Tap-to-Set Location" : "🟢 Enable Tap-to-Set GPS Location",
            "🏛️ Teleport to Student Union",
            "📚 Teleport to Hitt Library",
            "🌲 Teleport to Memory Mall",
            "🐎 Teleport to Pegasus Circle",
            "🚀 Teleport to Engineering I & II",
            "🎭 Teleport to UCF Arena",
            isAutoWalking ? "⏹️ Stop Auto-Walk Patrol" : "🚶‍♂️ Start Auto-Walk Patrol (Test 50m Unlocking)",
            "📌 Generate Test Voice Drop at Current Location"
        };

        new AlertDialog.Builder(this)
                .setTitle("🛠️ Developer Simulation Controls")
                .setItems(options, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            isDevSimMode = !isDevSimMode;
                            Toast.makeText(this, isDevSimMode ? "Dev Sim Mode ON - Tap map to set location!" : "Dev Sim Mode OFF", Toast.LENGTH_SHORT).show();
                            if (!isDevSimMode) {
                                isAutoWalking = false;
                                if (autoWalkRunnable != null) autoWalkHandler.removeCallbacks(autoWalkRunnable);
                                if (lastPhysicalLocation != null) updateLiveUserMarker(new LatLng(lastPhysicalLocation.getLatitude(), lastPhysicalLocation.getLongitude()));
                            }
                            break;
                        case 1:
                            isDevSimMode = true;
                            updateLiveUserMarker(UCF_STUDENT_UNION);
                            moveCameraTo(UCF_STUDENT_UNION, "Student Union");
                            break;
                        case 2:
                            isDevSimMode = true;
                            updateLiveUserMarker(UCF_LIBRARY);
                            moveCameraTo(UCF_LIBRARY, "John C. Hitt Library");
                            break;
                        case 3:
                            isDevSimMode = true;
                            updateLiveUserMarker(UCF_MEMORY_MALL);
                            moveCameraTo(UCF_MEMORY_MALL, "Memory Mall");
                            break;
                        case 4:
                            isDevSimMode = true;
                            updateLiveUserMarker(UCF_PEGASUS_CIRCLE);
                            moveCameraTo(UCF_PEGASUS_CIRCLE, "Pegasus Circle");
                            break;
                        case 5:
                            isDevSimMode = true;
                            updateLiveUserMarker(UCF_ENGINEERING_1);
                            moveCameraTo(UCF_ENGINEERING_1, "Engineering I & II");
                            break;
                        case 6:
                            isDevSimMode = true;
                            updateLiveUserMarker(UCF_ARENA);
                            moveCameraTo(UCF_ARENA, "Addition Financial Arena");
                            break;
                        case 7:
                            toggleAutoWalkPatrol();
                            break;
                        case 8:
                            generateTestVoiceDropAtSimLocation();
                            break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void toggleAutoWalkPatrol() {
        if (isAutoWalking) {
            isAutoWalking = false;
            if (autoWalkRunnable != null) {
                autoWalkHandler.removeCallbacks(autoWalkRunnable);
                autoWalkRunnable = null;
            }
            Toast.makeText(this, "⏹️ Auto-Walk Patrol stopped.", Toast.LENGTH_SHORT).show();
        } else {
            isAutoWalking = true;
            isDevSimMode = true;
            Toast.makeText(this, "🚶‍♂️ Auto-Walk Patrol started! Testing 50m geofence unlocking...", Toast.LENGTH_LONG).show();

            autoWalkRunnable = new Runnable() {
                private int step = 0;
                private final LatLng[] path = {
                    UCF_STUDENT_UNION,
                    new LatLng(28.6028, -81.2005),
                    UCF_LIBRARY,
                    new LatLng(28.6035, -81.1995),
                    UCF_MEMORY_MALL,
                    UCF_STUDENT_UNION
                };

                @Override
                public void run() {
                    if (!isAutoWalking || mapLibreMap == null) return;

                    currentSimulatedTarget = path[step % path.length];
                    mapLibreMap.animateCamera(CameraUpdateFactory.newLatLng(currentSimulatedTarget));
                    step++;

                    autoWalkHandler.postDelayed(this, 3000);
                }
            };

            autoWalkHandler.post(autoWalkRunnable);
        }
    }

    private void generateTestVoiceDropAtSimLocation() {
        String title = "Drop by Dev Tester (dev@ucf.edu)";
        String snippet = "Length: 0:15 • UCF Campus";
        addVoicePinMarker(currentSimulatedTarget, title, snippet, null);
        Toast.makeText(this, "📌 Test Voice Drop pinned at current simulated location!", Toast.LENGTH_SHORT).show();
    }

    private Icon getEmptyTransparentIcon() {
        if (emptyTransparentIcon != null) return emptyTransparentIcon;
        Bitmap bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        emptyTransparentIcon = IconFactory.getInstance(this).fromBitmap(bitmap);
        return emptyTransparentIcon;
    }

    private Icon getCustomVoicePinIcon() {
        if (customVoicePinIcon != null) return customVoicePinIcon;

        try {
            int sizePx = (int) (48 * getResources().getDisplayMetrics().density);
            Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx + 16, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);

            Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            circlePaint.setColor(Color.parseColor("#FDC804")); // UCF Gold

            Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            borderPaint.setColor(Color.WHITE);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(5);

            int cx = sizePx / 2;
            int cy = sizePx / 2;
            int radius = sizePx / 2 - 4;

            // Pointer triangle
            Path pointerPath = new Path();
            pointerPath.moveTo(cx - 10, cy + radius - 2);
            pointerPath.lineTo(cx + 10, cy + radius - 2);
            pointerPath.lineTo(cx, sizePx + 12);
            pointerPath.close();

            canvas.drawPath(pointerPath, circlePaint);
            canvas.drawCircle(cx, cy, radius, circlePaint);
            canvas.drawCircle(cx, cy, radius, borderPaint);

            // Draw Sound Wave Microphone Icon in center
            Drawable micIcon = ContextCompat.getDrawable(this, R.drawable.ic_campus_mic);
            if (micIcon != null) {
                Drawable wrapped = DrawableCompat.wrap(micIcon).mutate();
                DrawableCompat.setTint(wrapped, Color.parseColor("#121212"));
                int inset = (int) (11 * getResources().getDisplayMetrics().density);
                wrapped.setBounds(inset, inset, sizePx - inset, sizePx - inset);
                wrapped.draw(canvas);
            }

            customVoicePinIcon = IconFactory.getInstance(this).fromBitmap(bitmap);
        } catch (Exception e) {
            Log.e(TAG, "Error generating custom UCF voice pin icon", e);
        }

        return customVoicePinIcon;
    }

    private Icon createBuildingBadgeIcon(String text) {
        if (buildingIconCache.containsKey(text)) {
            return buildingIconCache.get(text);
        }

        try {
            Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setColor(Color.parseColor("#121212"));
            textPaint.setTextSize(11 * getResources().getDisplayMetrics().density);
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

            int textWidth = (int) textPaint.measureText(text);
            int paddingHoriz = (int) (9 * getResources().getDisplayMetrics().density);

            int width = textWidth + (paddingHoriz * 2);
            int height = (int) (24 * getResources().getDisplayMetrics().density);

            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);

            Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bgPaint.setColor(Color.WHITE);

            Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            borderPaint.setColor(Color.parseColor("#FDC804")); // UCF Gold Border
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(2 * getResources().getDisplayMetrics().density);

            RectF rect = new RectF(2, 2, width - 2, height - 2);
            float rx = 12 * getResources().getDisplayMetrics().density;

            canvas.drawRoundRect(rect, rx, rx, bgPaint);
            canvas.drawRoundRect(rect, rx, rx, borderPaint);

            Paint.FontMetrics fontMetrics = textPaint.getFontMetrics();
            float baseline = (height - fontMetrics.bottom + fontMetrics.top) / 2 - fontMetrics.top;

            canvas.drawText(text, paddingHoriz, baseline, textPaint);

            Icon icon = IconFactory.getInstance(this).fromBitmap(bitmap);
            buildingIconCache.put(text, icon);
            return icon;
        } catch (Exception e) {
            Log.e(TAG, "Error generating building badge icon", e);
            return null;
        }
    }

    private void addBuildingNameLabels() {
        if (mapLibreMap == null) return;
        addBuildingLabelMarker(UCF_STUDENT_UNION, "🏛️ Student Union");
        addBuildingLabelMarker(UCF_LIBRARY, "📚 John C. Hitt Library");
        addBuildingLabelMarker(UCF_MEMORY_MALL, "🌲 Memory Mall");
        addBuildingLabelMarker(UCF_PEGASUS_CIRCLE, "🐎 Millican Hall / Pegasus Circle");
        addBuildingLabelMarker(UCF_ENGINEERING_1, "🚀 Engineering I");
        addBuildingLabelMarker(UCF_ENGINEERING_2, "🚀 Engineering II");
        addBuildingLabelMarker(UCF_L3HARRIS, "💻 L3Harris Center");
        addBuildingLabelMarker(UCF_CB1, "🏫 Classroom Bldg I (CB1)");
        addBuildingLabelMarker(UCF_CB2, "🏫 Classroom Bldg II (CB2)");
        addBuildingLabelMarker(UCF_MATH_SCI, "🔬 Mathematical Sciences (MSB)");
        addBuildingLabelMarker(UCF_CHEMISTRY, "🧪 Chemistry Building");
        addBuildingLabelMarker(UCF_BIOLOGY, "🧬 Biological Sciences");
        addBuildingLabelMarker(UCF_VISUAL_ARTS, "🎨 Visual Arts Building");
        addBuildingLabelMarker(UCF_MUSIC_HALL, "🎵 Music Hall");
        addBuildingLabelMarker(UCF_BUSINESS_1, "💼 College of Business (BA1)");
        addBuildingLabelMarker(UCF_BUSINESS_2, "📊 Business Admin II (BA2)");
        addBuildingLabelMarker(UCF_ARENA, "🎭 Addition Financial Arena");
        addBuildingLabelMarker(UCF_HEALTH_CENTER, "🏥 UCF Health Center");
        addBuildingLabelMarker(UCF_SRC, "🎓 Student Resource Center");
        addBuildingLabelMarker(UCF_TREVOR_COLBOURN, "🏢 Trevor Colbourn Hall");
        addBuildingLabelMarker(UCF_RWC, "🏋️ Recreation & Wellness (RWC)");
        addBuildingLabelMarker(UCF_STADIUM, "🏈 FNB Stadium");
    }

    private void addBuildingLabelMarker(LatLng position, String labelText) {
        if (mapLibreMap == null) return;
        Icon badgeIcon = createBuildingBadgeIcon(labelText);
        if (badgeIcon != null) {
            float initialZoom = (float) mapLibreMap.getCameraPosition().zoom;
            Icon initialIcon = initialZoom >= 16.2f ? badgeIcon : getEmptyTransparentIcon();

            Marker marker = mapLibreMap.addMarker(new MarkerOptions()
                    .position(position)
                    .title(labelText)
                    .snippet("UCF Campus Landmark")
                    .setIcon(initialIcon));

            buildingMarkerObjects.put(labelText, marker);
        }
    }

    private void loadUserAvatarHeader() {
        ImageView settingsAvatarIcon = findViewById(R.id.settings_avatar_icon);
        if (settingsAvatarIcon == null) return;

        FirebaseUser currentUser = mAuth != null ? mAuth.getCurrentUser() : null;
        SharedPreferences prefs = getSharedPreferences("profile_prefs", MODE_PRIVATE);

        String userAvatarKey = currentUser != null ? "saved_avatar_path_" + currentUser.getUid() : "saved_avatar_path";
        String localAvatarPath = prefs.getString(userAvatarKey, prefs.getString("saved_avatar_path", null));

        if (!TextUtils.isEmpty(localAvatarPath)) {
            File avatarFile = new File(localAvatarPath);
            if (avatarFile.exists()) {
                settingsAvatarIcon.setPadding(0, 0, 0, 0);
                settingsAvatarIcon.setImageTintList(null);
                Glide.with(this)
                        .load(avatarFile)
                        .circleCrop()
                        .into(settingsAvatarIcon);
            }
        }

        // Fetch avatar photo Base64 / URL from Cloud Firestore so it stays synced across sessions & devices!
        if (currentUser != null && firestoreHelper != null) {
            firestoreHelper.getUserFromFirestore(currentUser.getUid(), documentSnapshot -> {
                if (isFinishing() || isDestroyed()) return;
                if (documentSnapshot.exists()) {
                    String firestoreAvatar = documentSnapshot.getString("avatar_url");
                    if (!TextUtils.isEmpty(firestoreAvatar)) {
                        settingsAvatarIcon.setPadding(0, 0, 0, 0);
                        settingsAvatarIcon.setImageTintList(null);

                        if (firestoreAvatar.startsWith("data:image/")) {
                            try {
                                byte[] decodedBytes = Base64.decode(firestoreAvatar.substring(firestoreAvatar.indexOf(",") + 1), Base64.DEFAULT);
                                Glide.with(this).load(decodedBytes).circleCrop().into(settingsAvatarIcon);
                            } catch (Exception e) {
                                Log.e(TAG, "Error decoding base64 avatar for header", e);
                            }
                        } else {
                            File avatarFile = new File(firestoreAvatar);
                            if (avatarFile.exists()) {
                                Glide.with(this).load(avatarFile).circleCrop().into(settingsAvatarIcon);
                            } else {
                                Glide.with(this).load(firestoreAvatar).circleCrop().into(settingsAvatarIcon);
                            }
                        }
                    }
                }
            });
        }
    }

    @Override
    public void onMapReady(@NonNull MapLibreMap map) {
        this.mapLibreMap = map;

        // Enable Full Map Zoom, Scroll, Double-Tap, Rotate & Tilt Gestures
        mapLibreMap.getUiSettings().setZoomGesturesEnabled(true);
        mapLibreMap.getUiSettings().setScrollGesturesEnabled(true);
        mapLibreMap.getUiSettings().setDoubleTapGesturesEnabled(true);
        mapLibreMap.getUiSettings().setRotateGesturesEnabled(true);
        mapLibreMap.getUiSettings().setTiltGesturesEnabled(true);

        // Hide MapLibre Logo & Attribution Watermark from bottom frame!
        mapLibreMap.getUiSettings().setLogoEnabled(false);
        mapLibreMap.getUiSettings().setAttributionEnabled(false);

        // Load Free Vector Street Map Style (CARTO Voyager / OpenStreetMap)
        String mapStyleUrl = "https://basemaps.cartocdn.com/gl/voyager-gl-style/style.json";

        mapLibreMap.setStyle(new Style.Builder().fromUri(mapStyleUrl), style -> {
            // Center map camera on UCF Student Union
            mapLibreMap.moveCamera(CameraUpdateFactory.newCameraPosition(
                    new CameraPosition.Builder()
                            .target(UCF_STUDENT_UNION)
                            .zoom(15.8)
                            .build()));

            // Add 22 UCF Campus Building Name Badges directly on map!
            addBuildingNameLabels();
            if (isDevSimMode || isUsableLocation(lastPhysicalLocation)) updateLiveUserMarker(currentSimulatedTarget);

            // Add Default UCF Voice Drop Pins with Author Names
            addVoicePinMarker(UCF_STUDENT_UNION, "Drop by Alex Knight (alex@ucf.edu)", "Length: 1:24 • Student Union", null);
            addVoicePinMarker(UCF_LIBRARY, "Drop by Sarah Knight (sarah@ucf.edu)", "Length: 0:45 • John C. Hitt Library", null);
            addVoicePinMarker(UCF_MEMORY_MALL, "Drop by Marcus UCF (marcus@ucf.edu)", "Length: 2:10 • Memory Mall", null);

            // Real-Time Firebase Listener using addSnapshotListener!
            loadVoiceDropsFromFirestoreRealtime();

            // Dynamic Zoom Visibility Listener: Building labels show ONLY when zoomed in close (zoom >= 16.2)
            mapLibreMap.addOnCameraMoveListener(() -> {
                float zoom = (float) mapLibreMap.getCameraPosition().zoom;
                boolean shouldShow = zoom >= 16.2f;

                for (Map.Entry<String, Marker> entry : buildingMarkerObjects.entrySet()) {
                    Marker marker = entry.getValue();
                    if (marker != null) {
                        if (shouldShow) {
                            Icon badge = createBuildingBadgeIcon(entry.getKey());
                            if (badge != null) marker.setIcon(badge);
                        } else {
                            marker.setIcon(getEmptyTransparentIcon());
                        }
                    }
                }
            });

            // Handle Marker Clicks -> Opens Callout Sheet (campus_map_sheet.xml) with 50m Geofence Unlocking!
            mapLibreMap.setOnMarkerClickListener(marker -> {
                String title = marker.getTitle();

                // If marker is a building name label badge, move camera to that building!
                if (title != null && (title.startsWith("🏛️") || title.startsWith("📚") || title.startsWith("🌲")
                        || title.startsWith("🐎") || title.startsWith("🚀") || title.startsWith("🎭")
                        || title.startsWith("🏫") || title.startsWith("🎓") || title.startsWith("💻")
                        || title.startsWith("🔬") || title.startsWith("🧪") || title.startsWith("🧬")
                        || title.startsWith("🎨") || title.startsWith("🎵") || title.startsWith("💼")
                        || title.startsWith("📊") || title.startsWith("🏥") || title.startsWith("🏢")
                        || title.startsWith("🏋️") || title.startsWith("🏈"))) {
                    moveCameraTo(marker.getPosition(), title);
                    return true;
                }

                VoicePin pin = findVoicePin(marker);
                if (pin != null) {
                    showDropCalloutSheet(pin);
                } else {
                    String audioPath = pinAudioPaths.get(title);
                    showDropCalloutSheet(title, marker.getSnippet(), audioPath, marker.getPosition());
                }
                return true;
            });

            // Handle Map Click in Dev Sim Mode -> Updates simulated location for placing pins!
            mapLibreMap.addOnMapClickListener(latLng -> {
                if (isDevSimMode) {
                    currentSimulatedTarget = latLng;
                    mapLibreMap.animateCamera(CameraUpdateFactory.newLatLng(latLng));
                    Toast.makeText(this, "Simulated position: " + String.format(java.util.Locale.US, "%.4f, %.4f", latLng.getLatitude(), latLng.getLongitude()), Toast.LENGTH_SHORT).show();
                }
                return true;
            });
        });
    }

    private void loadVoiceDropsFromFirestoreRealtime() {
        if (firestoreHelper == null || voiceMemosRealtimeRegistration != null) return;
        final int generation = ++mapListenerGeneration;

        voiceMemosRealtimeRegistration = firestoreHelper.listenToVoiceMemosRealtime((queryDocumentSnapshots, error) -> {
            if (generation != mapListenerGeneration || isDestroyed()) return;
            if (error != null) {
                Log.e(TAG, "Error in real-time voice_memos listener: " + error.getMessage(), error);
                return;
            }

            if (queryDocumentSnapshots != null) {
                // A new listener's first snapshot has no REMOVED events for time spent away.
                // Reconcile only a server snapshot; an incomplete offline cache must not erase pins.
                if (!queryDocumentSnapshots.getMetadata().isFromCache()) {
                    Set<String> present = new HashSet<>();
                    for (DocumentSnapshot doc : queryDocumentSnapshots.getDocuments()) present.add(doc.getId());
                    for (String id : new HashSet<>(cloudPinIds)) {
                        if (!present.contains(id)) removeVoicePin(id);
                    }
                }
                for (DocumentChange change : queryDocumentSnapshots.getDocumentChanges(MetadataChanges.INCLUDE)) {
                    DocumentSnapshot doc = change.getDocument();
                    String postId = doc.getId();
                    if (change.getType() == DocumentChange.Type.REMOVED) {
                        removeVoicePin(postId);
                        continue;
                    }

                    if (doc.getMetadata().hasPendingWrites()) continue;
                    cloudPinIds.add(postId);
                    Double lat = doc.getDouble("latitude");
                    Double lng = doc.getDouble("longitude");
                    String locName = doc.getString("location_name");
                    Long duration = doc.getLong("duration_seconds");
                    String audioUrl = doc.getString("audio_file_url");
                    String authorName = doc.getString("author_name");
                    String authorEmail = doc.getString("author_email");
                    String createAtRaw = doc.getString("create_at");

                    if (lat != null && lng != null && Double.isFinite(lat) && Double.isFinite(lng)
                            && Math.abs(lat) <= 90 && Math.abs(lng) <= 180) {
                        LatLng pos = new LatLng(lat, lng);
                        long dur = duration != null ? duration : 15;
                        long createdAtMs = System.currentTimeMillis();
                        if (createAtRaw != null) {
                            try { createdAtMs = Long.parseLong(createAtRaw); } catch (NumberFormatException ignored) {}
                        }

                        String name = !TextUtils.isEmpty(authorName) ? authorName : "Knights Student";
                        String email = !TextUtils.isEmpty(authorEmail) ? authorEmail : "student@ucf.edu";
                        String title = "Drop by " + name + " (" + email + ")";
                        String snippet = "Length: " + dur + "s • " + (locName != null ? locName : "UCF Campus");

                        addOrUpdateVoicePin(postId, pos, title, snippet, name, email, audioUrl, dur, createdAtMs);
                        VoicePin savedPin = voicePins.get(postId);
                        if (savedPin != null) savedPin.ownerUid = doc.getString("owner_uid");
                    } else {
                        removeVoicePin(postId);
                    }
                }
            }
        });
    }

    private void addOrUpdateVoicePin(String postId, LatLng position, String title, String snippet,
                                     String authorName, String authorEmail, String audioUrl,
                                     long durationSeconds, long createdAtMs) {
        if (mapLibreMap == null || title == null) return;
        if (BlockRepository.isUserBlocked(this, title)) {
            removeVoicePin(postId);
            return;
        }

        VoicePin existing = voicePins.get(postId);
        if (existing != null) {
            existing.marker.setPosition(position);
            existing.marker.setTitle(title);
            existing.marker.setSnippet(snippet);
            existing.audioUrl = audioUrl;
            existing.durationSeconds = durationSeconds;
            existing.createdAtMs = createdAtMs;
            if (audioUrl != null) pinAudioPaths.put(title, audioUrl);
            return;
        }

        MarkerOptions options = new MarkerOptions()
                .position(position)
                .title(title)
                .snippet(snippet);
        Icon customIcon = getCustomVoicePinIcon();
        if (customIcon != null) options.setIcon(customIcon);

        Marker marker = mapLibreMap.addMarker(options);
        VoicePin pin = new VoicePin(postId, marker, position, authorName, authorEmail, audioUrl, durationSeconds, createdAtMs);
        voicePins.put(postId, pin);
        if (audioUrl != null) pinAudioPaths.put(title, audioUrl);
        loadAvatarForMarker(marker, authorEmail);
    }

    private void addVoicePinMarker(LatLng position, String title, String snippet, String filePath) {
        if (mapLibreMap == null || title == null) return;

        // Hide voice drops from blocked accounts!
        if (BlockRepository.isUserBlocked(this, title)) {
            Log.d(TAG, "Voice drop hidden because user is blocked: " + title);
            return;
        }

        // Auto-delete expired voice drops (over 24 hours + bonus hours for likes)
        if (VoiceDropRepository.isDropExpired(this, title)) {
            Log.d(TAG, "Voice drop expired and auto-deleted: " + title);
            return;
        }

        long hoursLeft = VoiceDropRepository.getRemainingHours(this, title);
        String expirationNote = " • ⏳ " + (hoursLeft > 0 ? hoursLeft + "h left" : "<1h left");
        String fullSnippet = (snippet != null ? snippet : "UCF Campus") + expirationNote;

        if (filePath != null) {
            pinAudioPaths.put(title, filePath);
        }

        MarkerOptions options = new MarkerOptions()
                .position(position)
                .title(title)
                .snippet(fullSnippet);

        Icon customIcon = getCustomVoicePinIcon();
        if (customIcon != null) {
            options.setIcon(customIcon);
        }

        Marker marker = mapLibreMap.addMarker(options);
        loadAvatarForMarker(marker, extractEmailFromTitle(title));
    }

    private String extractEmailFromTitle(String title) {
        if (title == null) return null;
        int start = title.lastIndexOf('(');
        int end = title.lastIndexOf(')');
        if (start != -1 && end != -1 && end > start) {
            return title.substring(start + 1, end).trim();
        }
        return null;
    }

    private Bitmap createCircularAvatarBitmap(Bitmap avatarBitmap) {
        int sizePx = (int) (52 * getResources().getDisplayMetrics().density);
        Bitmap output = Bitmap.createBitmap(sizePx, sizePx + 16, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);

        Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        circlePaint.setColor(Color.parseColor("#FDC804")); // UCF Gold ring

        Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setColor(Color.WHITE);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(4);

        int cx = sizePx / 2;
        int cy = sizePx / 2 - 4;
        int radius = sizePx / 2 - 4;

        // Pointer triangle at bottom
        Path pointerPath = new Path();
        pointerPath.moveTo(cx - 10, cy + radius - 2);
        pointerPath.lineTo(cx + 10, cy + radius - 2);
        pointerPath.lineTo(cx, sizePx + 12);
        pointerPath.close();

        canvas.drawPath(pointerPath, circlePaint);
        canvas.drawCircle(cx, cy, radius, circlePaint);

        // Draw circular cropped avatar inside
        if (avatarBitmap != null) {
            BitmapShader shader = new BitmapShader(
                    Bitmap.createScaledBitmap(avatarBitmap, radius * 2, radius * 2, true),
                    Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP
            );
            Paint avatarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            avatarPaint.setShader(shader);
            canvas.drawCircle(cx, cy, radius - 2, avatarPaint);
        }

        canvas.drawCircle(cx, cy, radius, borderPaint);
        return output;
    }

    private void loadAvatarForMarker(Marker marker, String authorEmail) {
        if (marker == null || TextUtils.isEmpty(authorEmail)) return;

        // Fetch user's Base64 avatar photo from Cloud Firestore across all devices and PCs!
        if (firestoreHelper != null) {
            firestoreHelper.getAvatarUrlByEmail(authorEmail, avatarUrl -> {
                if (!TextUtils.isEmpty(avatarUrl)) {
                    loadBitmapUrlIntoMarker(marker, avatarUrl);
                } else {
                    FirebaseUser currentUser = mAuth != null ? mAuth.getCurrentUser() : null;
                    if (currentUser != null && authorEmail.equalsIgnoreCase(currentUser.getEmail())) {
                        String uid = currentUser.getUid();
                        File avatarFile = new File(getFilesDir(), "user_avatar_" + uid + ".png");
                        if (avatarFile.exists()) {
                            loadBitmapIntoMarker(marker, avatarFile);
                        }
                    }
                }
            });
        }
    }

    private void loadBitmapIntoMarker(Marker marker, File file) {
        if (isFinishing() || isDestroyed()) return;
        Glide.with(this)
                .asBitmap()
                .load(file)
                .circleCrop()
                .into(new CustomTarget<Bitmap>() {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource, Transition<? super Bitmap> transition) {
                        try {
                            Bitmap pinBmp = createCircularAvatarBitmap(resource);
                            Icon avatarIcon = IconFactory.getInstance(CampusMapActivity.this).fromBitmap(pinBmp);
                            marker.setIcon(avatarIcon);
                        } catch (Exception e) {
                            Log.e(TAG, "Error setting avatar pin icon", e);
                        }
                    }
                    @Override
                    public void onLoadCleared(@NonNull Drawable placeholder) {}
                });
    }

    private void loadBitmapUrlIntoMarker(Marker marker, String url) {
        if (isFinishing() || isDestroyed()) return;
        if (url == null) return;

        Object imageModel = url;
        if (url.startsWith("data:image/")) {
            try {
                imageModel = Base64.decode(url.substring(url.indexOf(",") + 1), Base64.DEFAULT);
            } catch (Exception ignored) {}
        }

        Glide.with(this)
                .asBitmap()
                .load(imageModel)
                .circleCrop()
                .into(new CustomTarget<Bitmap>() {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource, Transition<? super Bitmap> transition) {
                        try {
                            Bitmap pinBmp = createCircularAvatarBitmap(resource);
                            Icon avatarIcon = IconFactory.getInstance(CampusMapActivity.this).fromBitmap(pinBmp);
                            marker.setIcon(avatarIcon);
                        } catch (Exception e) {
                            Log.e(TAG, "Error setting avatar pin icon URL", e);
                        }
                    }
                    @Override
                    public void onLoadCleared(@NonNull Drawable placeholder) {}
                });
    }

    private void setupLandmarkChips() {
        View chipTrending = findViewById(R.id.chip_trending);
        View chipStudentUnion = findViewById(R.id.chip_student_union);
        View chipLibrary = findViewById(R.id.chip_library);
        View chipMemoryMall = findViewById(R.id.chip_memory_mall);
        View chipPegasusCircle = findViewById(R.id.chip_pegasus_circle);
        View chipEngineering = findViewById(R.id.chip_engineering);
        View chipArena = findViewById(R.id.chip_arena);

        if (chipTrending != null) {
            chipTrending.setOnClickListener(v -> showTrendingVoiceDrop());
        }
        if (chipStudentUnion != null) {
            chipStudentUnion.setOnClickListener(v -> moveCameraTo(UCF_STUDENT_UNION, "Student Union"));
        }
        if (chipLibrary != null) {
            chipLibrary.setOnClickListener(v -> moveCameraTo(UCF_LIBRARY, "John C. Hitt Library"));
        }
        if (chipMemoryMall != null) {
            chipMemoryMall.setOnClickListener(v -> moveCameraTo(UCF_MEMORY_MALL, "Memory Mall"));
        }
        if (chipPegasusCircle != null) {
            chipPegasusCircle.setOnClickListener(v -> moveCameraTo(UCF_PEGASUS_CIRCLE, "Pegasus Circle"));
        }
        if (chipEngineering != null) {
            chipEngineering.setOnClickListener(v -> moveCameraTo(UCF_ENGINEERING_1, "Engineering I & II"));
        }
        if (chipArena != null) {
            chipArena.setOnClickListener(v -> moveCameraTo(UCF_ARENA, "Addition Financial Arena"));
        }
    }

    private void showTrendingVoiceDrop() {
        if (mapLibreMap == null) return;

        // Find drop pin with highest likes count
        VoicePin topDrop = null;
        int maxLikes = -1;

        for (VoicePin pin : voicePins.values()) {
            String title = pin.marker.getTitle();
            int likes = VoiceDropRepository.getLikes(this, pin.id);
            if (likes >= maxLikes) {
                maxLikes = likes;
                topDrop = pin;
            }
        }

        if (topDrop != null) {
            mapLibreMap.animateCamera(CameraUpdateFactory.newCameraPosition(
                    new CameraPosition.Builder()
                            .target(topDrop.marker.getPosition())
                            .zoom(16.5)
                            .build()));

            Toast.makeText(this, "🔥 Showing #1 top-trending voice drop on campus! (" + (maxLikes > 0 ? maxLikes : 1) + " ❤️ Likes)", Toast.LENGTH_LONG).show();
            showDropCalloutSheet(topDrop);
        } else {
            moveCameraTo(UCF_STUDENT_UNION, "Student Union (#1 Popular Spot)");
        }
    }

    private void moveCameraTo(LatLng target, String label) {
        if (mapLibreMap != null) {
            mapLibreMap.animateCamera(CameraUpdateFactory.newCameraPosition(
                    new CameraPosition.Builder()
                            .target(target)
                            .zoom(16.5)
                            .build()));
            Toast.makeText(this, "Centered on " + label, Toast.LENGTH_SHORT).show();
        }
    }

    private void checkAndRequestAppPermissions() {
        boolean hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        boolean hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;

        if (!hasMic || !hasLocation || !hasNotif) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appPermissionsLauncher.launch(new String[]{
                        Manifest.permission.RECORD_AUDIO,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.POST_NOTIFICATIONS
                });
            } else {
                appPermissionsLauncher.launch(new String[]{
                        Manifest.permission.RECORD_AUDIO,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                });
            }
        }
    }

    private void setupRealGpsLocationTracking() {
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        locationListener = new LocationListener() {
            @Override public void onLocationChanged(@NonNull Location location) { acceptPhysicalLocation(location); }
            @Override public void onProviderDisabled(@NonNull String provider) {
                if (!isDevSimMode) Toast.makeText(CampusMapActivity.this,
                        "Location provider disabled. Enable device location for nearby drops.", Toast.LENGTH_LONG).show();
            }
            @Override public void onProviderEnabled(@NonNull String provider) { }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
    }

    private void acceptPhysicalLocation(Location location) {
        if (!isUsableLocation(location)) return;
        if (isUsableLocation(lastPhysicalLocation)
                && location.getElapsedRealtimeNanos() < lastPhysicalLocation.getElapsedRealtimeNanos()) return;
        lastPhysicalLocation = new Location(location);
        if (!isDevSimMode) updateLiveUserMarker(new LatLng(location.getLatitude(), location.getLongitude()));
    }

    static boolean isUsableLocation(Location location) {
        if (location == null || !location.hasAccuracy() || !Float.isFinite(location.getAccuracy())
                || location.getAccuracy() < 0 || location.getAccuracy() > MAX_LOCATION_ACCURACY_METERS
                || !Double.isFinite(location.getLatitude()) || Math.abs(location.getLatitude()) > 90
                || !Double.isFinite(location.getLongitude()) || Math.abs(location.getLongitude()) > 180) return false;
        long age = SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos();
        return location.getElapsedRealtimeNanos() > 0 && age >= 0 && age <= MAX_LOCATION_AGE_NANOS;
    }

    private String locationProblem() {
        if (isDevSimMode) return null;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return "Allow precise location in app permissions to post or unlock nearby drops.";
        if (locationManager == null || (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                && !locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)))
            return "Device location is off. Enable it to post or unlock nearby drops.";
        if (!isUsableLocation(lastPhysicalLocation))
            return "Waiting for a fresh location accurate to 50m. Move outdoors and try again.";
        return null;
    }

    private boolean requireUsableLocation() {
        startGpsUpdates();
        String problem = locationProblem();
        if (problem == null) return true;
        Toast.makeText(this, problem, Toast.LENGTH_LONG).show();
        return false;
    }

    private void startGpsUpdates() {
        if (!mapResumed || gpsUpdatesStarted || locationManager == null || locationListener == null) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        try {
            for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                if (!locationManager.isProviderEnabled(provider)) continue;
                locationManager.requestLocationUpdates(provider, 2000, 1.0f, locationListener);
                gpsUpdatesStarted = true;
                Location cached = locationManager.getLastKnownLocation(provider);
                if (cached != null) acceptPhysicalLocation(cached);
            }
        } catch (SecurityException | IllegalArgumentException e) {
            Log.e(TAG, "Could not start location updates", e);
        }
    }

    private void stopGpsUpdates() {
        gpsUpdatesStarted = false;
        if (locationManager != null && locationListener != null) {
            try {
                locationManager.removeUpdates(locationListener);
            } catch (Exception ignored) {}
        }
    }

    private void startRecording(String replyToUsername, String parentDropId) {
        openRecorder(replyToUsername, parentDropId, null);
    }

    private void openRecorder(String replyToUsername, String parentDropId, Bundle draft) {
        if (isFinishing() || (recorderSheet != null && recorderSheet.isShowing())) return;
        if (mAuth.getCurrentUser() == null) {
            Toast.makeText(this, "Please sign in before recording a voice drop.", Toast.LENGTH_LONG).show();
            return;
        }
        recordingReplyTo = replyToUsername;
        recordingParentId = parentDropId;

        recorderSheet = new VoiceRecorderSheet(this, replyToUsername, (audioFile, durationSeconds) -> {
            FirebaseUser currentUser = mAuth.getCurrentUser();
            if (currentUser == null) {
                Toast.makeText(this, "Please sign in before posting. Your recording is still available.", Toast.LENGTH_LONG).show();
                return false;
            }
            SharedPreferences privacyPrefs = getSharedPreferences("privacy_prefs", MODE_PRIVATE);
            boolean isAnon = privacyPrefs.getBoolean("anonymous_memos", false);

            String authorName = "Knight Student";
            if (currentUser != null) {
                if (!TextUtils.isEmpty(currentUser.getDisplayName())) {
                    authorName = currentUser.getDisplayName();
                } else if (!TextUtils.isEmpty(currentUser.getEmail())) {
                    String email = currentUser.getEmail();
                    String prefix = email.split("@")[0];
                    authorName = prefix.substring(0, 1).toUpperCase(Locale.US) + prefix.substring(1);
                }
            }

            if (isAnon) {
                authorName = "Anonymous Knight";
            }

            String authorEmail = (currentUser != null && !TextUtils.isEmpty(currentUser.getEmail()))
                    ? currentUser.getEmail()
                    : "student@ucf.edu";

            String durationStr = String.format(Locale.US, "%d:%02d", durationSeconds / 60, durationSeconds % 60);

            if (parentDropId != null && !parentDropId.isEmpty()) {
                String replyAudio = fileToBase64Audio(audioFile);
                if (TextUtils.isEmpty(replyAudio)) {
                    Toast.makeText(this, "Could not read the recording. Your draft is still available.", Toast.LENGTH_LONG).show();
                    return false;
                }
                VoiceCommentsSheet.CommentItem commentItem = new VoiceCommentsSheet.CommentItem(
                        authorName + " (" + authorEmail + ")",
                        System.currentTimeMillis(),
                        durationStr,
                        replyToUsername != null ? "@" + replyToUsername : null,
                        0,
                        replyAudio
                );
                VoiceDropRepository.addComment(CampusMapActivity.this, parentDropId, commentItem);

                Toast.makeText(CampusMapActivity.this, "🎉 Voice response posted!", Toast.LENGTH_SHORT).show();

                VoicePin parent = voicePins.get(parentDropId);
                showCommentsSheet(parentDropId, parent != null ? parent.marker.getTitle() : "Voice drop", "UCF Campus");
            } else {
                String locationError = locationProblem();
                if (locationError != null) {
                    recorderSheet.showPublishingState(false, locationError + " Your draft is still available.");
                    return false;
                }
                ConnectivityManager connectivity = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                NetworkCapabilities network = connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
                if (network == null || !network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    recorderSheet.showPublishingState(false, "You're offline. Reconnect and tap Post again. Your draft is still available.");
                    return false;
                }
                VoiceMemo memo = new VoiceMemo(
                        currentUser.getUid().hashCode(),
                        currentSimulatedTarget.getLatitude(), currentSimulatedTarget.getLongitude(),
                        "UCF Campus", "", (int) durationSeconds, isAnon, authorName, authorEmail,
                        "ACTIVE", String.valueOf(System.currentTimeMillis() + 86400000L),
                        String.valueOf(System.currentTimeMillis()));
                voicePublisher.publish(firestoreHelper, audioFile, memo, currentUser.getUid());
                return false;
            }
            return true;
        });

        if (draft != null && !recorderSheet.restoreDraftState(draft)) {
            Toast.makeText(this, "The recording draft is no longer available. Please record again.", Toast.LENGTH_LONG).show();
            recorderSheet = null;
            return;
        }
        recorderSheet.show();
        if (draft == null) recorderSheet.beginRecording();
    }

    private void startWaveformAnimation(RecordingWaveformView waveformView) {
        stopWaveformAnimation();
        if (waveformView == null) return;

        waveformRunnable = new Runnable() {
            @Override
            public void run() {
                if (dropPlayer != null && dropPlayer.isPlaying()) {
                    float randomAmp = 0.25f + (float) (Math.random() * 0.7f);
                    waveformView.addAmplitude(randomAmp);
                    waveformHandler.postDelayed(this, 90);
                } else {
                    stopWaveformAnimation();
                }
            }
        };

        waveformHandler.post(waveformRunnable);
    }

    private void stopWaveformAnimation() {
        if (waveformRunnable != null) {
            waveformHandler.removeCallbacks(waveformRunnable);
            waveformRunnable = null;
        }
    }

    private boolean requireDropLocation(LatLng position, boolean ownerExempt) {
        if (ownerExempt) return true;
        if (!requireUsableLocation()) return false;
        if (position == null) return false;
        float[] distance = new float[1];
        Location.distanceBetween(currentSimulatedTarget.getLatitude(), currentSimulatedTarget.getLongitude(),
                position.getLatitude(), position.getLongitude(), distance);
        if (distance[0] <= 50f) return true;
        Toast.makeText(this, "Voice drop locked. Move within 50m to listen or reply.", Toast.LENGTH_LONG).show();
        return false;
    }

    private void showDropCalloutSheet(VoicePin pin) {
        showDropCalloutSheet(pin, pin.marker.getTitle(), pin.marker.getSnippet(), pin.audioUrl, pin.marker.getPosition());
    }

    private void showDropCalloutSheet(String title, String description, String audioFilePath, LatLng pinLatLng) {
        showDropCalloutSheet(null, title, description, audioFilePath, pinLatLng);
    }

    private void showDropCalloutSheet(VoicePin pin, String title, String description, String audioFilePath, LatLng pinLatLng) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        sheet.setContentView(R.layout.campus_map_sheet);

        TextView titleTv = sheet.findViewById(R.id.campus_sheet_title);
        TextView descTv = sheet.findViewById(R.id.campus_sheet_description);
        RecordingWaveformView playbackWaveform = sheet.findViewById(R.id.playback_waveform);

        if (titleTv != null && !TextUtils.isEmpty(title)) {
            titleTv.setText(title);

            // Tapping owner's title opens User Profile Screen!
            titleTv.setOnClickListener(v -> {
                releaseDropPlayer();
                sheet.dismiss();
                Intent intent = new Intent(CampusMapActivity.this, UserProfileActivity.class);
                intent.putExtra("user_name", title);
                startActivity(intent);
            });
        }

        // Check if current user is the owner of this voice drop!
        FirebaseUser currentUser = mAuth.getCurrentUser();
        boolean isMyDrop = false;

        if (currentUser != null) {
            String myUid = currentUser.getUid();
            String userEmail = currentUser.getEmail();
            String userName = currentUser.getDisplayName();
            if ((pin != null && myUid.equals(pin.ownerUid)) ||
                (userEmail != null && !userEmail.isEmpty() && title.contains(userEmail)) ||
                (userName != null && !userName.isEmpty() && title.contains(userName))) {
                isMyDrop = true;
            }
        }

        // Calculate 50m Geofence Distance!
        float distanceMeters = 0.0f;
        String locationError = locationProblem();
        boolean isUnlocked = isMyDrop;

        if (locationError == null && pinLatLng != null && currentSimulatedTarget != null) {
            float[] results = new float[1];
            Location.distanceBetween(
                    currentSimulatedTarget.getLatitude(), currentSimulatedTarget.getLongitude(),
                    pinLatLng.getLatitude(), pinLatLng.getLongitude(),
                    results
            );
            distanceMeters = results[0];
            // Voice drop owners bypass 50m geofence and unlock from anywhere!
            isUnlocked = isMyDrop || (distanceMeters <= 50.0f);
        }

        if (descTv != null) {
            String statusNote;
            if (isMyDrop) {
                statusNote = " • 👑 Your Drop (Unlocked Everywhere)";
            } else if (locationError != null) {
                statusNote = " • " + locationError;
            } else if (isUnlocked) {
                statusNote = " • 🔓 Unlocked (" + (int) distanceMeters + "m away)";
            } else {
                statusNote = " • 🔒 LOCKED (" + (int) distanceMeters + "m away - get within 50m)";
            }
            descTv.setText((description != null ? description : "UCF Campus") + statusNote);
        }

        final boolean canPlay = isUnlocked;
        final boolean ownerExempt = isMyDrop;

        // PLAY Button with 50m Geofence Security Check & Waveform Animation!
        View btnPlay = sheet.findViewById(R.id.btn_play_drop);
        if (btnPlay != null) {
            Button playBtn = (Button) btnPlay;

            playBtn.setText(canPlay ? "PLAY" : "🔒 LOCKED");
            playBtn.setOnClickListener(v -> {
                    if (dropPlayer != null && dropPlayer.isPlaying()) {
                        dropPlayer.pause();
                        playBtn.setText("PLAY");
                        stopWaveformAnimation();
                        Toast.makeText(CampusMapActivity.this, "Playback paused", Toast.LENGTH_SHORT).show();
                    } else {
                        if (!requireDropLocation(pinLatLng, ownerExempt)) return;
                        playBtn.setEnabled(false);
                        playBtn.setText("...");
                        releaseDropPlayer();
                        dropPlayer = new MediaPlayer();
                        final MediaPlayer loadingPlayer = dropPlayer;

                        firestoreHelper.getVoiceMemoAudio(this, audioFilePath)
                                .addOnSuccessListener(playFile -> {
                                    if (dropPlayer != loadingPlayer) return;
                                    try {
                                        loadingPlayer.setDataSource(playFile.getAbsolutePath());
                                        loadingPlayer.setOnPreparedListener(mp -> {
                                            if (dropPlayer != loadingPlayer) return;
                                            if (!requireDropLocation(pinLatLng, ownerExempt)) {
                                                releaseDropPlayer();
                                                playBtn.setEnabled(true);
                                                playBtn.setText("PLAY");
                                                return;
                                            }
                                            playBtn.setEnabled(true);
                                            playBtn.setText("PAUSE");
                                            loadingPlayer.start();
                                            startWaveformAnimation(playbackWaveform);
                                        });
                                        loadingPlayer.setOnCompletionListener(mp -> {
                                            playBtn.setText("PLAY");
                                            stopWaveformAnimation();
                                            releaseDropPlayer();
                                        });
                                        loadingPlayer.setOnErrorListener((mp, what, extra) -> {
                                            if (dropPlayer == loadingPlayer) {
                                                releaseDropPlayer();
                                                playBtn.setEnabled(true);
                                                playBtn.setText("PLAY");
                                                Toast.makeText(this, "Could not play this recording. Please try again.", Toast.LENGTH_LONG).show();
                                            }
                                            return true;
                                        });
                                        loadingPlayer.prepareAsync();
                                    } catch (Exception e) {
                                        Log.e(TAG, "Audio playback error", e);
                                        releaseDropPlayer();
                                        playBtn.setEnabled(true);
                                        playBtn.setText("PLAY");
                                        Toast.makeText(this, "Could not play this recording. Please try again.", Toast.LENGTH_LONG).show();
                                    }
                                })
                                .addOnFailureListener(e -> {
                                    if (dropPlayer != loadingPlayer) return;
                                    releaseDropPlayer();
                                    playBtn.setEnabled(true);
                                    playBtn.setText("PLAY");
                                    Toast.makeText(this, "Could not load this recording. Please try again.", Toast.LENGTH_LONG).show();
                                });
                    }
                });
        }

        // REPLY Button with 50m Geofence Security Check!
        View btnReply = sheet.findViewById(R.id.btn_reply_drop);
        if (btnReply != null) {
            Button replyBtn = (Button) btnReply;
            replyBtn.setText(canPlay ? "REPLY" : "🔒 LOCKED");
            replyBtn.setOnClickListener(v -> {
                    if (!requireDropLocation(pinLatLng, ownerExempt)) return;
                    stopWaveformAnimation();
                    releaseDropPlayer();
                    sheet.dismiss();
                    showCommentsSheet(pin != null ? pin.id : title, title, description);
                });
        }

        // Report Pin Button -> Opens Report User Screen passing reported user & drop info
        View btnReport = sheet.findViewById(R.id.btn_report_drop);
        if (btnReport != null) {
            btnReport.setOnClickListener(v -> {
                stopWaveformAnimation();
                releaseDropPlayer();
                sheet.dismiss();
                Intent intent = new Intent(CampusMapActivity.this, ReportUserActivity.class);
                intent.putExtra("reported_user_name", title);
                intent.putExtra("reported_drop_title", description);
                startActivity(intent);
            });
        }

        // Keep developer hiding local; cloud deletion belongs only to the actual owner.
        boolean ownsStoredPin = pin != null && currentUser != null
                && (!TextUtils.isEmpty(pin.ownerUid) ? currentUser.getUid().equals(pin.ownerUid)
                : currentUser.getEmail() != null && currentUser.getEmail().equalsIgnoreCase(pin.authorEmail));
        TextView btnDelete = sheet.findViewById(R.id.btn_delete_drop);
        if (btnDelete != null) {
            btnDelete.setVisibility(ownsStoredPin || isDevSimMode ? View.VISIBLE : View.GONE);
            btnDelete.setText(ownsStoredPin ? "🗑️ Delete My Drop" : "🛠️ Hide Locally (Dev)");
            btnDelete.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle(ownsStoredPin ? "Delete your voice drop?" : "Hide this pin locally?")
                    .setMessage(ownsStoredPin ? "This removes the post and its recording for everyone."
                            : "Developer action: the cloud post is unchanged and may reappear after refresh.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton(ownsStoredPin ? "Delete" : "Hide", (dialog, which) -> {
                        if (!ownsStoredPin) {
                            if (pin != null) removeVoicePin(pin.id);
                            else if (mapLibreMap != null) {
                                for (Marker marker : mapLibreMap.getMarkers()) {
                                    if (title.equals(marker.getTitle())) { mapLibreMap.removeMarker(marker); break; }
                                }
                            }
                            sheet.dismiss();
                            Toast.makeText(this, "Pin hidden locally. Cloud data is unchanged.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        FirebaseUser user = mAuth.getCurrentUser();
                        if (user == null) {
                            Toast.makeText(this, "Please sign in to delete your voice drop.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        btnDelete.setEnabled(false);
                        btnDelete.setText("Deleting…");
                        firestoreHelper.deleteOwnVoiceMemo(pin.id, user.getUid(), user.getEmail())
                                .addOnSuccessListener(this, unused -> {
                                    removeVoicePin(pin.id);
                                    pinAudioPaths.remove(title);
                                    sheet.dismiss();
                                    Toast.makeText(this, "Voice drop deleted.", Toast.LENGTH_LONG).show();
                                })
                                .addOnFailureListener(this, error -> {
                                    if (!sheet.isShowing()) return;
                                    btnDelete.setEnabled(true);
                                    btnDelete.setText("🗑️ Delete My Drop");
                                    Toast.makeText(this, "Could not delete this drop. Reconnect and try again.", Toast.LENGTH_LONG).show();
                                });
                    }).show());
        }

        // Close Button
        View closeBtn = sheet.findViewById(R.id.campus_sheet_close);
        if (closeBtn != null) {
            closeBtn.setOnClickListener(v -> {
                stopWaveformAnimation();
                releaseDropPlayer();
                sheet.dismiss();
            });
        }

        sheet.setOnDismissListener(dialog -> {
            stopWaveformAnimation();
            releaseDropPlayer();
        });
        sheet.show();
    }

    private VoicePin findVoicePin(Marker marker) {
        for (VoicePin pin : voicePins.values()) {
            if (pin.marker.equals(marker)) return pin;
        }
        return null;
    }

    private void removeVoicePin(String postId) {
        cloudPinIds.remove(postId);
        VoicePin pin = voicePins.remove(postId);
        if (pin != null && mapLibreMap != null) mapLibreMap.removeMarker(pin.marker);
    }

    private void renderPublishingState(VoicePublishViewModel.State state) {
        if (recorderSheet == null || !recorderSheet.isShowing()) return;
        if (state.success) {
            recorderSheet.completePublishing();
            Toast.makeText(this, "Voice drop published!", Toast.LENGTH_LONG).show();
            voicePublisher.clearResult();
        } else if (state.busy || state.error != null) {
            recorderSheet.showPublishingState(state.busy, state.error);
        }
    }

    private void releaseDropPlayer() {
        stopWaveformAnimation();
        if (dropPlayer != null) {
            try {
                if (dropPlayer.isPlaying()) dropPlayer.stop();
                dropPlayer.reset();
                dropPlayer.release();
            } catch (Exception e) {
                Log.e(TAG, "Error releasing dropPlayer", e);
            } finally {
                dropPlayer = null;
            }
        }
    }

    private void showCommentsSheet(String dropId, String title, String authorLocation) {
        VoiceCommentsSheet commentsSheet = new VoiceCommentsSheet(this, dropId, title, authorLocation, replyToUsername -> {
            startRecording(replyToUsername, dropId);
        });
        commentsSheet.show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mapView != null) mapView.onStart();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) mapView.onResume();
        mapResumed = true;
        startGpsUpdates();
        if (mapLibreMap != null && mapLibreMap.getStyle() != null) loadVoiceDropsFromFirestoreRealtime();
        ThemeUtils.applyTheme(this);
        loadUserAvatarHeader();

        // Show/hide dev simulation controls based on easter egg unlock status
        SharedPreferences prefs = getSharedPreferences("AudioGraffitiPrefs", MODE_PRIVATE);
        boolean devUnlocked = prefs.getBoolean("dev_mode_unlocked", false);
        View btnDevSim = findViewById(R.id.btn_dev_sim);
        if (btnDevSim != null) {
            btnDevSim.setVisibility(devUnlocked ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    protected void onPause() {
        mapResumed = false;
        super.onPause();
        if (mapView != null) mapView.onPause();
        stopGpsUpdates();
    }

    @Override
    protected void onStop() {
        if (mapView != null) mapView.onStop();
        if (recorderSheet != null) {
            recorderSheet.stopForLifecycle();
        }
        if (voiceMemosRealtimeRegistration != null) {
            mapListenerGeneration++;
            voiceMemosRealtimeRegistration.remove();
            voiceMemosRealtimeRegistration = null;
        }
        isAutoWalking = false;
        if (autoWalkRunnable != null) {
            autoWalkHandler.removeCallbacks(autoWalkRunnable);
            autoWalkRunnable = null;
        }
        stopWaveformAnimation();
        releaseDropPlayer();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        if (mapLibreMap != null) outState.putParcelable("campus_camera", mapLibreMap.getCameraPosition());
        outState.putDouble("campus_lat", currentSimulatedTarget.getLatitude());
        outState.putDouble("campus_lng", currentSimulatedTarget.getLongitude());
        outState.putBoolean("campus_dev_sim", isDevSimMode);
        outState.putParcelable("campus_physical_location", lastPhysicalLocation);
        if (recorderSheet != null && recorderSheet.isShowing()) {
            outState.putBundle("recorder_draft", recorderSheet.saveDraftState());
            outState.putString("recorder_reply_to", recordingReplyTo);
            outState.putString("recorder_parent_id", recordingParentId);
        }
        if (mapView != null) mapView.onSaveInstanceState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (mapView != null) mapView.onLowMemory();
    }

    @Override
    protected void onDestroy() {
        if (mapView != null) mapView.onDestroy();
        if (recorderSheet != null) {
            if (isChangingConfigurations()) recorderSheet.dismissForRecreation();
            else recorderSheet.dismiss();
        }
        if (voiceMemosRealtimeRegistration != null) {
            mapListenerGeneration++;
            voiceMemosRealtimeRegistration.remove();
            voiceMemosRealtimeRegistration = null;
        }
        isAutoWalking = false;
        if (autoWalkRunnable != null) {
            autoWalkHandler.removeCallbacks(autoWalkRunnable);
            autoWalkRunnable = null;
        }
        stopWaveformAnimation();
        releaseDropPlayer();
        stopGpsUpdates();
        super.onDestroy();
    }
}
