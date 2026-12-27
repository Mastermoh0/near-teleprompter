package com.mastermoh.near;

import android.content.Context;
import android.content.SharedPreferences;

final class PrompterSettings {
    static final int SAFE_OFF = 0, SAFE_9_16 = 1, SAFE_16_9 = 2;
    static final int QUALITY_720 = 0, QUALITY_1080 = 1, QUALITY_4K = 2;

    private final SharedPreferences prefs;
    PrompterSettings(Context context) { prefs = context.getSharedPreferences("reader", Context.MODE_PRIVATE); }

    int textSize() { return Math.max(18, Math.min(42, prefs.getInt("textSize", 26))); }
    void textSize(int value) { prefs.edit().putInt("textSize", Math.max(18, Math.min(42, value))).apply(); }

    int pace() { return Math.max(60, Math.min(220, prefs.getInt("pace", 120))); }
    void pace(int value) { prefs.edit().putInt("pace", Math.max(60, Math.min(220, value))).apply(); }

    int width() { return Math.max(0, Math.min(2, prefs.getInt("width", 1))); }
    void width(int value) { prefs.edit().putInt("width", Math.max(0, Math.min(2, value))).apply(); }

    boolean countdown() { return prefs.getBoolean("countdown", true); }
    void countdown(boolean value) { prefs.edit().putBoolean("countdown", value).apply(); }

    int panelOpacity() { return Math.max(0, Math.min(100, prefs.getInt("cameraPanelOpacity", 55))); }
    void panelOpacity(int value) { prefs.edit().putInt("cameraPanelOpacity", Math.max(0, Math.min(100, value))).apply(); }

    int textOpacity() { return Math.max(0, Math.min(100, prefs.getInt("cameraTextOpacity", 100))); }
    void textOpacity(int value) { prefs.edit().putInt("cameraTextOpacity", Math.max(0, Math.min(100, value))).apply(); }

    boolean mirror() { return prefs.getBoolean("mirror", false); }
    void mirror(boolean value) { prefs.edit().putBoolean("mirror", value).apply(); }

    boolean eyeLine() { return prefs.getBoolean("eyeLine", true); }
    void eyeLine(boolean value) { prefs.edit().putBoolean("eyeLine", value).apply(); }

    boolean grid() { return prefs.getBoolean("grid", false); }
    void grid(boolean value) { prefs.edit().putBoolean("grid", value).apply(); }

    boolean level() { return prefs.getBoolean("level", false); }
    void level(boolean value) { prefs.edit().putBoolean("level", value).apply(); }

    int safeZone() { return Math.max(SAFE_OFF, Math.min(SAFE_16_9, prefs.getInt("safeZone", SAFE_OFF))); }
    void safeZone(int value) { prefs.edit().putInt("safeZone", Math.max(SAFE_OFF, Math.min(SAFE_16_9, value))).apply(); }

    boolean fillLight() { return prefs.getBoolean("fillLight", false); }
    void fillLight(boolean value) { prefs.edit().putBoolean("fillLight", value).apply(); }

    boolean stabilization() { return prefs.getBoolean("stabilization", true); }
    void stabilization(boolean value) { prefs.edit().putBoolean("stabilization", value).apply(); }

    boolean highFps() { return prefs.getBoolean("highFps", false); }
    void highFps(boolean value) { prefs.edit().putBoolean("highFps", value).apply(); }

    boolean remoteKeys() { return prefs.getBoolean("remoteKeys", true); }
    void remoteKeys(boolean value) { prefs.edit().putBoolean("remoteKeys", value).apply(); }

    int quality() { return Math.max(QUALITY_720, Math.min(QUALITY_4K, prefs.getInt("quality", QUALITY_1080))); }
    void quality(int value) { prefs.edit().putInt("quality", Math.max(QUALITY_720, Math.min(QUALITY_4K, value))).apply(); }

    int x() { return prefs.getInt("x", -1); }
    int y() { return prefs.getInt("y", -1); }
    void position(int x, int y) { prefs.edit().putInt("x", x).putInt("y", y).apply(); }
}
