package com.mastermoh.near;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

/** Lightweight preview-time mic level sampler; stopped before CameraX recording begins to avoid mic contention. */
final class AudioLevelMeter {
    interface Listener { void onLevel(float normalized); }
    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private Thread thread;

    AudioLevelMeter(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    synchronized void start() {
        if (running) return;
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        running = true;
        thread = new Thread(this::loop, "NearAudioMeter");
        thread.start();
    }

    synchronized void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            try { thread.join(250); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            thread = null;
        }
    }

    private void loop() {
        int rate = 16000;
        int minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) { running = false; return; }
        AudioRecord recorder = null;
        try {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
            recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, 2048));
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) return;
            recorder.startRecording();
            short[] buf = new short[1024];
            while (running) {
                int read = recorder.read(buf, 0, buf.length);
                if (read > 0) {
                    double sum = 0;
                    for (int i = 0; i < read; i++) sum += buf[i] * (double) buf[i];
                    double rms = Math.sqrt(sum / read);
                    float normalized = (float) Math.max(0.0, Math.min(1.0, (20.0 * Math.log10(Math.max(1.0, rms) / 32768.0) + 52.0) / 52.0));
                    main.post(() -> { if (running) listener.onLevel(normalized); });
                }
            }
        } catch (SecurityException | IllegalStateException ignored) {
        } finally {
            if (recorder != null) {
                try { if (recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) recorder.stop(); } catch (IllegalStateException ignored) { }
                recorder.release();
            }
        }
    }

    static float fromCameraDb(double db) {
        if (Double.isNaN(db) || Double.isInfinite(db)) return 0f;
        return (float) Math.max(0.0, Math.min(1.0, (db + 52.0) / 52.0));
    }
}
