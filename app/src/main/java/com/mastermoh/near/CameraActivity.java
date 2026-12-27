package com.mastermoh.near;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Range;
import android.view.Choreographer;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExposureState;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.Preview;
import androidx.camera.core.ZoomState;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.FileOutputOptions;
import androidx.camera.video.MediaStoreOutputOptions;
import androidx.camera.video.PendingRecording;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class CameraActivity extends AppCompatActivity implements SensorEventListener {
    static volatile boolean visible;
    private static final int CAMERA_PERMISSION = 10, AUDIO_PERMISSION = 11;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ScrollSession session = new ScrollSession();
    private final ExecutorService fileChecks = Executors.newSingleThreadExecutor();
    private ProcessCameraProvider provider;
    private Camera camera;
    private VideoCapture<Recorder> capture;
    private Recording recording;
    private PreviewView preview;
    private CameraOverlayView overlay;
    private ReaderView reader;
    private PrompterSettings settings;
    private TakeStore takeStore;
    private AudioLevelMeter audioMeter;
    private SensorManager sensorManager;
    private LinearLayout panel, zoomBar, exposureRow;
    private FrameLayout stage;
    private MaterialButton recordButton, playButton, qualityButton, permissionButton, aeLockButton;
    private IconButton flipButton, reviewButton, retakeButton, gridButton, lightButton;
    private Slider exposureSlider;
    private TextView status, exposureLabel;
    private String scriptId, scriptTitle, scriptText;
    private List<ScriptSections.Section> sections;
    private final List<Quality> supportedQualities = new ArrayList<>();
    private boolean front = true, ready, saving, audio, leaving, foreground, framePosted, destroyed;
    private boolean canFlip, canSelectQuality, focusLocked, pendingRetake;
    private int countdown;
    private float sectionStartOffset;
    private String lastSessionTakeId;
    private File legacyFile;
    private BottomSheetDialog settingsSheet;
    private float dragY, panelY;
    private final Runnable clearFocusReticle = () -> { if (!focusLocked && overlay != null) overlay.clearFocusReticle(); };

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override public void doFrame(long nanos) {
            framePosted = false;
            if (session.playing()) {
                session.tick(nanos); reader.setOffset((float) session.position());
                if (session.playing()) scheduleFrame(); else updateControls();
            }
        }
    };
    private final Runnable countdownTick = new Runnable() {
        @Override public void run() {
            if (!foreground || countdown == 0) return;
            countdown--;
            if (countdown == 0) { reader.setCountdown(null); startRecording(); }
            else { reader.setCountdown(Integer.toString(countdown)); handler.postDelayed(this, 1000); }
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_camera);
        ScreenInsets.apply(this, findViewById(R.id.camera_root));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        settings = new PrompterSettings(this);
        takeStore = new TakeStore(this);
        ScriptStore.Script current = new ScriptStore(this).current();
        scriptId = current.id;
        scriptTitle = current.title;
        scriptText = current.body;
        sections = ScriptSections.parse(scriptText);
        if (state != null) front = state.getBoolean("front", true);

        preview = findViewById(R.id.camera_preview);
        overlay = findViewById(R.id.camera_overlay);
        reader = findViewById(R.id.camera_reader);
        panel = findViewById(R.id.camera_panel);
        stage = findViewById(R.id.camera_stage);
        zoomBar = findViewById(R.id.camera_zoom_bar);
        exposureRow = findViewById(R.id.camera_exposure_row);
        exposureSlider = findViewById(R.id.camera_exposure_slider);
        exposureLabel = findViewById(R.id.camera_exposure_label);
        aeLockButton = findViewById(R.id.camera_ae_lock);
        status = findViewById(R.id.camera_status);
        recordButton = findViewById(R.id.camera_record);
        playButton = findViewById(R.id.camera_script_play);
        qualityButton = findViewById(R.id.camera_quality);
        permissionButton = findViewById(R.id.camera_permission);

        audioMeter = new AudioLevelMeter(this, level -> {
            if (foreground && recording == null) overlay.setAudio(true, level);
        });
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);

        addIcon(R.id.camera_back_slot, IconButton.Icon.BACK, getString(R.string.back_to_script)).setOnClickListener(v -> leave());
        gridButton = addIcon(R.id.camera_grid_slot, IconButton.Icon.GRID, getString(R.string.camera_grid));
        gridButton.setOnClickListener(v -> { settings.grid(!settings.grid()); applyOverlaySettings(); });
        lightButton = addIcon(R.id.camera_light_slot, IconButton.Icon.LIGHT, getString(R.string.camera_fill_light));
        lightButton.setOnClickListener(v -> { settings.fillLight(!settings.fillLight()); applyOverlaySettings(); });
        flipButton = addIcon(R.id.camera_flip_slot, IconButton.Icon.FLIP, getString(R.string.flip_camera));
        flipButton.setOnClickListener(v -> { front = !front; focusLocked = false; overlay.clearFocusReticle(); bindCamera(); });

        if (!sections.isEmpty()) {
            View slot = findViewById(R.id.camera_sections_slot);
            slot.setVisibility(View.VISIBLE);
            addIcon(R.id.camera_sections_slot, IconButton.Icon.SECTIONS, getString(R.string.camera_sections)).setOnClickListener(v -> showSectionsDialog());
        }

        addIcon(R.id.camera_restart_slot, IconButton.Icon.RESTART, getString(R.string.camera_restart)).setOnClickListener(v -> {
            pauseScript(); sectionStartOffset = 0; session.restart(); reader.setOffset(0); updateControls();
        });
        retakeButton = addIcon(R.id.camera_retake_slot, IconButton.Icon.RETAKE, getString(R.string.camera_retake));
        retakeButton.setOnClickListener(v -> triggerRetake());
        addIcon(R.id.camera_settings_slot, IconButton.Icon.SETTINGS, getString(R.string.camera_reader_settings)).setOnClickListener(v -> showStudioSettings());
        reviewButton = addIcon(R.id.camera_review_slot, IconButton.Icon.VIDEO, getString(R.string.camera_review));
        reviewButton.setOnClickListener(v -> openTakesReview());

        recordButton.setOnClickListener(v -> {
            if (countdown > 0) cancelCountdown();
            else if (recording != null) stopRecording();
            else if (ready && !saving) requestRecording();
        });
        playButton.setOnClickListener(v -> toggleScript());
        qualityButton.setOnClickListener(v -> cycleQuality());
        aeLockButton.setOnClickListener(v -> toggleAeAfLock());
        permissionButton.setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                if (getPreferences(MODE_PRIVATE).getBoolean("askedCamera", false) && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA))
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                else askForCamera();
            } else bindCamera();
        });

        setupPreviewGestures();
        reader.setListener(new ReaderView.Listener() {
            public void onScrub(float delta) { pauseScript(); session.seek(session.position() + delta); reader.setOffset((float) session.position()); }
            public void onTap() { toggleScript(); }
            public void onLayoutReady() { configureSession(); }
        });
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            resizePanel();
            int[] stageLoc = new int[2], overlayLoc = new int[2];
            stage.getLocationInWindow(stageLoc);
            overlay.getLocationInWindow(overlayLoc);
            overlay.setAudioAnchorBottom(stageLoc[1] - overlayLoc[1] + stage.getHeight());
        });
        findViewById(R.id.camera_drag_handle).setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) { dragY = event.getRawY(); panelY = panel.getY(); return true; }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                panel.setY(Math.max(0, Math.min(stage.getHeight() - panel.getHeight(), panelY + event.getRawY() - dragY))); return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) { v.performClick(); return true; }
            return true;
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        });

        adaptLayout();
        applyReader();
        applyOverlaySettings();
        updateControls();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) askForCamera();
    }

    private void setupPreviewGestures() {
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapUp(MotionEvent e) {
                focusAt(e.getX(), e.getY(), false);
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                focusAt(e.getX(), e.getY(), true);
            }
        });
        preview.setOnTouchListener((v, event) -> {
            detector.onTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
            return true;
        });
    }

    private void focusAt(float x, float y, boolean lock) {
        if (camera == null || !ready) return;
        MeteringPoint point = preview.getMeteringPointFactory().createPoint(x, y);
        FocusMeteringAction.Builder action = new FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE);
        if (lock) action.disableAutoCancel();
        else action.setAutoCancelDuration(3, TimeUnit.SECONDS);
        focusLocked = lock;
        camera.getCameraControl().startFocusAndMetering(action.build());
        overlay.showFocus(x, y, lock);
        handler.removeCallbacks(clearFocusReticle);
        if (!lock) handler.postDelayed(clearFocusReticle, 1600);
        updateAeLockButton();
    }

    private void toggleAeAfLock() {
        if (camera == null || !ready) return;
        if (focusLocked) {
            focusLocked = false;
            camera.getCameraControl().cancelFocusAndMetering();
            overlay.clearFocusReticle();
            updateAeLockButton();
        } else {
            focusAt(preview.getWidth() / 2f, preview.getHeight() / 2f, true);
        }
    }

    private void updateAeLockButton() {
        if (aeLockButton == null) return;
        aeLockButton.setText(focusLocked ? R.string.camera_locked : R.string.camera_lock);
        aeLockButton.setTextColor(focusLocked ? 0xFFE5B567 : getColor(R.color.near_reader_text));
    }

    private void setupExposureControls() {
        if (camera == null) { exposureRow.setVisibility(View.GONE); return; }
        ExposureState state = camera.getCameraInfo().getExposureState();
        if (!state.isExposureCompensationSupported()) { exposureRow.setVisibility(View.GONE); return; }
        Range<Integer> range = state.getExposureCompensationRange();
        if (range.getUpper() <= range.getLower()) { exposureRow.setVisibility(View.GONE); return; }
        exposureRow.setVisibility(View.VISIBLE);
        exposureSlider.clearOnChangeListeners();
        exposureSlider.setValueFrom(range.getLower());
        exposureSlider.setValueTo(range.getUpper());
        exposureSlider.setStepSize(1);
        int current = Math.max(range.getLower(), Math.min(range.getUpper(), state.getExposureCompensationIndex()));
        exposureSlider.setValue(current);
        float stepEv = state.getExposureCompensationStep().floatValue();
        exposureLabel.setText(String.format(Locale.getDefault(), "%+.1f EV", current * stepEv));
        exposureSlider.addOnChangeListener((s, val, fromUser) -> {
            if (!fromUser || camera == null) return;
            int idx = Math.round(val);
            camera.getCameraControl().setExposureCompensationIndex(idx);
            exposureLabel.setText(String.format(Locale.getDefault(), "%+.1f EV", idx * stepEv));
        });
        updateAeLockButton();
    }

    private void setupZoomPills() {
        zoomBar.removeAllViews();
        if (camera == null) { zoomBar.setVisibility(View.GONE); return; }
        ZoomState zoom = camera.getCameraInfo().getZoomState().getValue();
        if (zoom == null || zoom.getMaxZoomRatio() <= zoom.getMinZoomRatio() + 0.1f) {
            zoomBar.setVisibility(View.GONE);
            return;
        }
        float min = zoom.getMinZoomRatio(), max = zoom.getMaxZoomRatio();
        List<Float> presets = new ArrayList<>();
        if (min <= 0.75f) presets.add(Math.max(min, 0.7f));
        presets.add(1.0f);
        if (max >= 2.0f) presets.add(2.0f);
        if (presets.size() <= 1) { zoomBar.setVisibility(View.GONE); return; }
        zoomBar.setVisibility(View.VISIBLE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC141310);
        bg.setCornerRadius(dp(20));
        zoomBar.setBackground(bg);
        for (float ratio : presets) {
            MaterialButton pill = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            pill.setText(ratio < 1f ? "0.7x" : String.format(Locale.US, "%.0fx", ratio));
            pill.setTextSize(12);
            pill.setMinWidth(dp(44));
            pill.setMinimumWidth(dp(44));
            pill.setMinHeight(dp(32));
            pill.setMinimumHeight(dp(32));
            pill.setInsetTop(0);
            pill.setInsetBottom(0);
            pill.setPadding(dp(10), 0, dp(10), 0);
            pill.setStrokeWidth(0);
            pill.setTextColor(getColor(R.color.near_reader_text));
            pill.setOnClickListener(v -> {
                if (camera != null) camera.getCameraControl().setZoomRatio(ratio);
                highlightZoomPill(ratio);
            });
            pill.setTag(ratio);
            zoomBar.addView(pill);
        }
        highlightZoomPill(1.0f);
    }

    private void highlightZoomPill(float activeRatio) {
        for (int i = 0; i < zoomBar.getChildCount(); i++) {
            MaterialButton b = (MaterialButton) zoomBar.getChildAt(i);
            float r = (Float) b.getTag();
            boolean selected = Math.abs(r - activeRatio) < 0.05f;
            b.setTextColor(selected ? 0xFFE5B567 : getColor(R.color.near_reader_text));
        }
    }

    private void applyOverlaySettings() {
        overlay.setGrid(settings.grid());
        overlay.setLevel(settings.level());
        overlay.setSafeZone(settings.safeZone());
        overlay.setFillLight(settings.fillLight());
        gridButton.active(settings.grid() || settings.safeZone() != PrompterSettings.SAFE_OFF || settings.level());
        lightButton.active(settings.fillLight());
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = settings.fillLight() ? 1.0f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        updateLevelSensor();
    }

    private void updateLevelSensor() {
        if (sensorManager == null) return;
        sensorManager.unregisterListener(this);
        if (foreground && settings.level()) {
            Sensor accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (accel != null) sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        float x = event.values[0], y = event.values[1];
        float angle = (float) Math.toDegrees(Math.atan2(x, y));
        overlay.setRollDegrees(angle);
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (settings != null && settings.remoteKeys()) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) toggleScript();
                return true;
            }
            if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_CAMERA) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    if (countdown > 0) cancelCountdown();
                    else if (recording != null) stopRecording();
                    else if (ready && !saving) requestRecording();
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void showSectionsDialog() {
        String[] labels = new String[sections.size() + 1];
        labels[0] = getString(R.string.section_beginning);
        for (int i = 0; i < sections.size(); i++) labels[i + 1] = sections.get(i).label;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.camera_sections)
                .setItems(labels, (d, which) -> {
                    pauseScript();
                    sectionStartOffset = which == 0 ? 0f : reader.offsetForCharacter(sections.get(which - 1).offset);
                    session.seek(sectionStartOffset);
                    reader.setOffset((float) session.position());
                    updateControls();
                }).show();
    }

    private void triggerRetake() {
        if (saving || countdown > 0) return;
        if (recording != null) {
            pendingRetake = true;
            stopRecording();
        } else if (ready) {
            if (lastSessionTakeId != null) {
                takeStore.delete(this, lastSessionTakeId);
                lastSessionTakeId = null;
            }
            rewindToSectionStart();
            requestRecording();
        }
    }

    private void rewindToSectionStart() {
        pauseScript();
        session.seek(sectionStartOffset);
        reader.setOffset((float) session.position());
    }

    private void openTakesReview() {
        Intent intent = new Intent(this, ReviewActivity.class)
                .putExtra(ReviewActivity.EXTRA_SCRIPT_ID, scriptId)
                .putExtra(ReviewActivity.EXTRA_SCRIPT_TITLE, scriptTitle);
        startActivity(intent);
    }

    private IconButton addIcon(int slot, IconButton.Icon icon, String label) {
        IconButton button = new IconButton(this, icon, label);
        ((FrameLayout) findViewById(slot)).addView(button, new FrameLayout.LayoutParams(-1, -1));
        return button;
    }

    private void askForCamera() {
        getPreferences(MODE_PRIVATE).edit().putBoolean("askedCamera", true).apply();
        requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION);
    }

    private void loadProvider() {
        if (provider != null) { bindCamera(); return; }
        var future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (destroyed) return;
            try { provider = future.get(); if (foreground) bindCamera(); }
            catch (Exception error) { android.util.Log.w("NearCamera", "Camera provider unavailable", error); cameraError(); }
        }, ContextCompat.getMainExecutor(this));
    }

    private void cycleQuality() {
        if (supportedQualities.size() <= 1) return;
        Quality current = preferredQuality();
        int idx = supportedQualities.indexOf(current);
        Quality next = supportedQualities.get((idx + 1) % supportedQualities.size());
        settings.quality(next == Quality.UHD ? PrompterSettings.QUALITY_4K : next == Quality.FHD ? PrompterSettings.QUALITY_1080 : PrompterSettings.QUALITY_720);
        bindCamera();
    }

    private Quality preferredQuality() {
        int q = settings.quality();
        return q == PrompterSettings.QUALITY_4K ? Quality.UHD : q == PrompterSettings.QUALITY_720 ? Quality.HD : Quality.FHD;
    }

    private void bindCamera() {
        if (provider == null) { loadProvider(); return; }
        if (!foreground || saving || recording != null || countdown > 0) return;
        ready = false; updateControls();
        try {
            CameraSelector selector = front ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA;
            if (!provider.hasCamera(selector)) { front = !front; selector = front ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA; }
            provider.unbindAll();
            Preview cameraPreview = new Preview.Builder().build();
            cameraPreview.setSurfaceProvider(preview.getSurfaceProvider());
            var info = provider.getCameraInfo(selector);
            List<Quality> all = QualitySelector.getSupportedQualities(info);
            if (all.isEmpty()) throw new IllegalStateException("No video quality available");
            supportedQualities.clear();
            if (all.contains(Quality.HD)) supportedQualities.add(Quality.HD);
            if (all.contains(Quality.FHD)) supportedQualities.add(Quality.FHD);
            if (all.contains(Quality.UHD)) supportedQualities.add(Quality.UHD);
            if (supportedQualities.isEmpty()) supportedQualities.add(all.get(0));
            Quality preferred = preferredQuality();
            Quality actual = supportedQualities.contains(preferred) ? preferred : supportedQualities.contains(Quality.FHD) ? Quality.FHD : supportedQualities.get(0);

            Recorder recorder = new Recorder.Builder().setQualitySelector(QualitySelector.from(actual)).build();
            VideoCapture.Builder<Recorder> captureBuilder = new VideoCapture.Builder<>(recorder);
            if (settings.stabilization() && Recorder.getVideoCapabilities(info).isStabilizationSupported()) {
                captureBuilder.setVideoStabilizationEnabled(true);
            }
            if (settings.highFps()) {
                captureBuilder.setTargetFrameRate(new Range<>(60, 60));
            }
            capture = captureBuilder.build();
            capture.setTargetRotation(preview.getDisplay().getRotation());
            try {
                camera = provider.bindToLifecycle(this, selector, cameraPreview, capture);
            } catch (IllegalArgumentException fpsUnsupported) {
                // Fall back to default frame rate if device camera rejects 60fps with current quality.
                capture = VideoCapture.withOutput(recorder);
                capture.setTargetRotation(preview.getDisplay().getRotation());
                camera = provider.bindToLifecycle(this, selector, cameraPreview, capture);
            }
            String qText = actual == Quality.UHD ? "4K" : actual == Quality.FHD ? "1080p" : actual == Quality.HD ? "720p" : "SD";
            qualityButton.setText(settings.highFps() ? qText + "·60" : qText);
            canSelectQuality = supportedQualities.size() > 1;
            canFlip = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) && provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
            ready = true;
            status.setText(R.string.camera_ready); permissionButton.setVisibility(View.GONE);
            setupExposureControls();
            setupZoomPills();
            updateControls();
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                audioMeter.start();
            }
        } catch (Exception error) { android.util.Log.w("NearCamera", "Could not bind camera", error); cameraError(); }
    }

    private void cameraError() {
        ready = false;
        status.setText(checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                ? R.string.camera_unavailable : R.string.camera_no_permission);
        permissionButton.setText(checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                ? R.string.retry_camera : R.string.allow_camera);
        permissionButton.setVisibility(View.VISIBLE); updateControls();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == CAMERA_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) loadProvider(); else cameraError();
        }
        if (requestCode == AUDIO_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginCountdown(true);
            else new MaterialAlertDialogBuilder(this).setTitle(R.string.camera_mic_title).setMessage(R.string.camera_mic_body)
                    .setNegativeButton(R.string.cancel, null).setNeutralButton(R.string.camera_silent, (d, w) -> beginCountdown(false))
                    .setPositiveButton(R.string.open_settings, (d, w) -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())))).show();
        }
    }

    private void requestRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginCountdown(true);
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
    }

    private void beginCountdown(boolean withAudio) {
        if (!foreground || !ready || recording != null || saving || countdown > 0) return;
        audio = withAudio; pauseScript();
        if (settings.countdown()) {
            countdown = 3; reader.setCountdown("3"); handler.postDelayed(countdownTick, 1000); updateControls();
        } else startRecording();
    }

    private void cancelCountdown() {
        handler.removeCallbacks(countdownTick); countdown = 0; reader.setCountdown(null); updateControls();
    }

    private void startRecording() {
        if (!foreground || !ready || capture == null) return;
        audioMeter.stop();
        try {
            String filename = "Near_" + new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date()) + ".mp4";
            PendingRecording pending;
            legacyFile = null;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Video.Media.DISPLAY_NAME, filename);
                values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Near");
                pending = capture.getOutput().prepareRecording(this, new MediaStoreOutputOptions.Builder(
                        getContentResolver(), MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(values).build());
            } else {
                File directory = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
                if (directory == null) directory = new File(getFilesDir(), "recordings");
                if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException();
                legacyFile = new File(directory, filename);
                pending = capture.getOutput().prepareRecording(this, new FileOutputOptions.Builder(legacyFile).build());
            }
            if (audio) {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    throw new SecurityException("Microphone permission changed before recording");
                pending = pending.withAudioEnabled();
            }
            recording = pending.start(ContextCompat.getMainExecutor(this), this::onVideoEvent);
            status.setText(R.string.camera_loading); updateControls();
        } catch (Exception error) { recording = null; saving = false; status.setText(R.string.camera_failed); updateControls(); }
    }

    private void onVideoEvent(VideoRecordEvent event) {
        if (event instanceof VideoRecordEvent.Start) {
            if (!foreground) { stopRecording(); return; }
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
            status.setText(audio ? R.string.camera_recording : R.string.camera_recording_silent);
            if (session.finished()) { session.seek(sectionStartOffset); reader.setOffset((float) session.position()); }
            startScript(); updateControls();
        } else if (event instanceof VideoRecordEvent.Status) {
            if (!saving && !destroyed) {
                long seconds = event.getRecordingStats().getRecordedDurationNanos() / 1_000_000_000;
                if (audio) {
                    overlay.setAudio(true, AudioLevelMeter.fromCameraDb(event.getRecordingStats().getAudioStats().getAudioAmplitude()));
                } else {
                    overlay.setAudio(false, 0f);
                }
                status.setText(getString(audio ? R.string.camera_recording : R.string.camera_recording_silent)
                        + String.format(Locale.getDefault(), " · %02d:%02d", seconds / 60, seconds % 60));
            }
        } else if (event instanceof VideoRecordEvent.Finalize) {
            recording = null; saving = true; pauseScript(); updateControls();
            VideoRecordEvent.Finalize result = (VideoRecordEvent.Finalize) event;
            Uri savedUri = legacyFile == null ? result.getOutputResults().getOutputUri()
                    : FileProvider.getUriForFile(this, getPackageName() + ".files", legacyFile);
            File file = legacyFile;
            boolean expectedAudio = audio;
            boolean discardForRetake = pendingRetake;
            pendingRetake = false;
            fileChecks.execute(() -> {
                if (discardForRetake) {
                    try { if (file != null) file.delete(); else if (!Uri.EMPTY.equals(savedUri)) getContentResolver().delete(savedUri, null, null); }
                    catch (RuntimeException ignored) { }
                    handler.post(() -> {
                        saving = false;
                        if (!destroyed && foreground) {
                            rewindToSectionStart();
                            updateControls();
                            requestRecording();
                        } else if (destroyed) fileChecks.shutdown();
                    });
                    return;
                }
                boolean playable = false, hasAudio = false;
                long durationMs = 0;
                MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                try {
                    metadata.setDataSource(this, savedUri);
                    durationMs = Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    playable = "yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)) && durationMs > 0;
                    hasAudio = "yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
                } catch (Exception ignored) { }
                finally { try { metadata.release(); } catch (java.io.IOException ignored) { } }
                final boolean valid = playable, sound = hasAudio;
                final long savedDuration = durationMs;
                if (!valid) {
                    try { if (file != null) file.delete(); else if (!Uri.EMPTY.equals(savedUri)) getContentResolver().delete(savedUri, null, null); }
                    catch (RuntimeException ignored) { }
                }
                handler.post(() -> {
                    saving = false;
                    if (valid) {
                        TakeStore.Take added = takeStore.add(scriptId, savedUri.toString(), savedDuration);
                        lastSessionTakeId = added.id;
                    }
                    if (!destroyed) {
                        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                        status.setText(!valid ? R.string.camera_failed : expectedAudio && !sound ? R.string.camera_audio_failed
                                : result.hasError() ? R.string.camera_partial : R.string.camera_saved);
                        updateControls();
                        if (leaving) finish(); else if (foreground) bindCameraAfterSave();
                    } else fileChecks.shutdown();
                });
            });
        }
    }

    private void bindCameraAfterSave() {
        CharSequence savedStatus = status.getText();
        bindCamera();
        if (ready) status.setText(savedStatus);
        updateControls();
    }

    private void stopRecording() {
        cancelCountdown(); pauseScript();
        if (recording != null && !saving) { saving = true; status.setText(R.string.camera_saving); recording.stop(); }
        updateControls();
    }

    private void leave() {
        if (saving) { leaving = true; return; }
        if (recording != null) new MaterialAlertDialogBuilder(this).setTitle(R.string.camera_stop_first).setMessage(R.string.camera_leave_body)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.camera_stop_leave, (d, w) -> { leaving = true; stopRecording(); }).show();
        else { cancelCountdown(); finish(); }
    }

    private void configureSession() { session.configure(reader.maxOffset(), reader.pixelsPerSecond(settings.pace())); }
    private void scheduleFrame() {
        if (!framePosted && foreground) { framePosted = true; Choreographer.getInstance().postFrameCallback(frame); }
    }
    private void pauseScript() { session.pause(); if (playButton != null) updateControls(); }
    private void startScript() { session.play(); scheduleFrame(); updateControls(); }
    private void toggleScript() {
        if (countdown > 0 || saving) return;
        if (session.playing()) pauseScript();
        else {
            if (session.finished()) { session.seek(sectionStartOffset); reader.setOffset((float) session.position()); }
            startScript();
        }
        updateControls();
    }

    private void applyReader() {
        double progress = reader.maxOffset() == 0 ? 0 : session.position() / reader.maxOffset();
        reader.setScript(scriptText, settings.textSize());
        reader.setCameraAppearance(settings.textOpacity());
        reader.setEyeLineBand(settings.eyeLine());
        reader.setMirrored(settings.mirror());
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.argb(Math.round(255 * settings.panelOpacity() / 100f), 20, 19, 16));
        background.setCornerRadius(dp(18));
        panel.setBackground(background); panel.setClipToOutline(true);
        configureSession(); session.seek(progress * reader.maxOffset()); reader.setOffset((float) session.position());
    }

    private void resizePanel() {
        if (stage.getHeight() <= 0) return;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) panel.getLayoutParams();
        int height = Math.min(dp(220), stage.getHeight());
        if (params.height != height) { params.height = height; panel.setLayoutParams(params); }
        panel.setY(Math.max(0, Math.min(stage.getHeight() - height, panel.getY())));
    }

    private void adaptLayout() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout body = findViewById(R.id.camera_body);
        body.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams stageParams = new LinearLayout.LayoutParams(landscape ? 0 : -1, landscape ? -1 : 0, 1);
        stageParams.setMargins(dp(12), dp(12), dp(12), dp(12)); stage.setLayoutParams(stageParams);
        View controls = findViewById(R.id.camera_controls);
        controls.setLayoutParams(new LinearLayout.LayoutParams(landscape ? dp(280) : -1, landscape ? -1 : -2));
    }

    private void updateControls() {
        if (recordButton == null) return;
        boolean busy = recording != null || saving || countdown > 0;
        recordButton.setEnabled(ready && !saving);
        recordButton.setText(saving ? R.string.camera_saving : countdown > 0 ? R.string.camera_cancel
                : recording != null ? R.string.camera_stop : R.string.camera_record);
        recordButton.setBackgroundTintList(ColorStateList.valueOf(recording != null ? 0xFFD93829 : getColor(R.color.near_accent)));
        recordButton.setTextColor(recording != null ? Color.WHITE : 0xFF0E2918);
        playButton.setEnabled(countdown == 0 && !saving);
        playButton.setText(session.playing() ? R.string.camera_pause : R.string.camera_play);
        qualityButton.setEnabled(!busy && ready && canSelectQuality);
        flipButton.setEnabled(!busy && ready && canFlip);
        retakeButton.setEnabled(ready && !saving && countdown == 0 && (recording != null || lastSessionTakeId != null));
        reviewButton.setEnabled(!busy && takeStore.hasAny(scriptId));
        flipButton.setAlpha(flipButton.isEnabled() ? 1f : 0.4f);
        retakeButton.setAlpha(retakeButton.isEnabled() ? 1f : 0.4f);
        reviewButton.setAlpha(reviewButton.isEnabled() ? 1f : 0.4f);
    }

    private void showStudioSettings() {
        settingsSheet = new BottomSheetDialog(this);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(dp(24), dp(12), dp(24), dp(24));
        TextView heading = new TextView(this); heading.setText(R.string.camera_reader_settings);
        heading.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleLarge);
        content.addView(heading);

        addSlider(content, R.string.text_size, 18, 42, 1, settings.textSize(), v -> { settings.textSize(v); applyReader(); });
        addSlider(content, R.string.speed, 60, 220, 5, settings.pace(), v -> { settings.pace(v); configureSession(); });
        addSlider(content, R.string.panel_opacity, 0, 100, 5, settings.panelOpacity(), v -> { settings.panelOpacity(v); applyReader(); });
        addSlider(content, R.string.letters_opacity, 0, 100, 5, settings.textOpacity(), v -> { settings.textOpacity(v); applyReader(); });

        addSwitch(content, R.string.eye_line_band, settings.eyeLine(), true, v -> { settings.eyeLine(v); applyReader(); });
        addSwitch(content, R.string.mirror_mode, settings.mirror(), true, v -> { settings.mirror(v); applyReader(); });

        TextView camHeading = new TextView(this); camHeading.setText(R.string.camera_tools_heading);
        camHeading.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        LinearLayout.LayoutParams camLp = new LinearLayout.LayoutParams(-1, -2); camLp.topMargin = dp(20);
        content.addView(camHeading, camLp);

        TextView safeLabel = new TextView(this); safeLabel.setText(R.string.camera_safe_zone);
        safeLabel.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge);
        LinearLayout.LayoutParams safeLp = new LinearLayout.LayoutParams(-1, -2); safeLp.topMargin = dp(12);
        content.addView(safeLabel, safeLp);

        MaterialButtonToggleGroup safeGroup = new MaterialButtonToggleGroup(this);
        safeGroup.setSingleSelection(true); safeGroup.setSelectionRequired(true);
        int[] safeLabels = {R.string.safe_off, R.string.safe_9_16, R.string.safe_16_9};
        for (int i = 0; i < safeLabels.length; i++) {
            MaterialButton btn = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btn.setId(View.generateViewId()); btn.setText(safeLabels[i]); btn.setTag(i);
            safeGroup.addView(btn, new LinearLayout.LayoutParams(0, dp(44), 1));
            if (settings.safeZone() == i) safeGroup.check(btn.getId());
        }
        safeGroup.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            View b = g.findViewById(id);
            if (b != null) { settings.safeZone((Integer) b.getTag()); applyOverlaySettings(); }
        });
        LinearLayout.LayoutParams grpLp = new LinearLayout.LayoutParams(-1, -2); grpLp.topMargin = dp(8);
        content.addView(safeGroup, grpLp);

        boolean idle = recording == null && !saving && countdown == 0;
        addSwitch(content, R.string.camera_grid, settings.grid(), true, v -> { settings.grid(v); applyOverlaySettings(); });
        addSwitch(content, R.string.camera_level, settings.level(), true, v -> { settings.level(v); applyOverlaySettings(); });
        addSwitch(content, R.string.camera_fill_light, settings.fillLight(), true, v -> { settings.fillLight(v); applyOverlaySettings(); });
        addSwitch(content, R.string.camera_stabilization, settings.stabilization(), idle, v -> { settings.stabilization(v); bindCamera(); });
        addSwitch(content, R.string.camera_60fps, settings.highFps(), idle, v -> { settings.highFps(v); bindCamera(); });
        addSwitch(content, R.string.camera_remote_keys, settings.remoteKeys(), true, v -> settings.remoteKeys(v));

        MaterialButton reset = new MaterialButton(this); reset.setText(R.string.reset_appearance);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(-1, dp(52)); resetParams.topMargin = dp(16);
        content.addView(reset, resetParams);
        reset.setOnClickListener(v -> { settings.panelOpacity(55); settings.textOpacity(100); settings.mirror(false); settings.eyeLine(true); applyReader(); settingsSheet.dismiss(); });

        scroll.addView(content); settingsSheet.setContentView(scroll); settingsSheet.show();
        ScreenInsets.protectNavigation(settingsSheet.getWindow(), settingsSheet.getWindow().getDecorView());
    }

    private interface BoolChange { void change(boolean value); }
    private void addSwitch(LinearLayout content, int label, boolean checked, boolean enabled, BoolChange change) {
        MaterialSwitch sw = new MaterialSwitch(this);
        sw.setText(label); sw.setChecked(checked); sw.setEnabled(enabled);
        sw.setTextColor(getColor(R.color.near_reader_text));
        sw.setMinHeight(dp(52));
        sw.setOnCheckedChangeListener((b, v) -> change.change(v));
        content.addView(sw, new LinearLayout.LayoutParams(-1, -2));
    }

    private interface SettingChange { void change(int value); }
    private void addSlider(LinearLayout content, int label, int min, int max, int step, int value, SettingChange change) {
        TextView text = new TextView(this); text.setText(getString(label) + "  " + value);
        text.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(14); content.addView(text, lp);
        Slider slider = new Slider(this); slider.setContentDescription(getString(label));
        slider.setValueFrom(min); slider.setValueTo(max); slider.setStepSize(step); slider.setValue(value);
        content.addView(slider, new LinearLayout.LayoutParams(-1, dp(48)));
        slider.addOnChangeListener((s, v, user) -> { int number = Math.round(v); text.setText(getString(label) + "  " + number); change.change(number); });
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onStart() {
        super.onStart(); foreground = true; visible = true;
        updateLevelSensor();
        preview.post(() -> { if (foreground && !destroyed && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) loadProvider(); });
    }
    @Override protected void onStop() {
        foreground = false; visible = false;
        audioMeter.stop();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        cancelCountdown(); stopRecording(); pauseScript();
        super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); state.putBoolean("front", front); }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config); stopRecording();
        adaptLayout();
        if (settingsSheet != null) settingsSheet.dismiss();
        if (capture != null && recording == null && !saving) capture.setTargetRotation(preview.getDisplay().getRotation());
        panel.setY(0); stage.post(this::resizePanel);
        if (recording == null && !saving) stage.post(this::bindCamera);
    }
    @Override protected void onDestroy() {
        destroyed = true;
        audioMeter.stop();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        handler.removeCallbacksAndMessages(null);
        Choreographer.getInstance().removeFrameCallback(frame);
        if (settingsSheet != null) settingsSheet.dismiss();
        if (recording == null && !saving) fileChecks.shutdown();
        super.onDestroy();
    }
}
