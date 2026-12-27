package com.mastermoh.near;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Single lightweight overlay for camera framing guides, horizon level, focus reticle, fill light, and live audio meter. */
public final class CameraOverlayView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean grid;
    private boolean level;
    private float rollDegrees;
    private int safeZone;
    private boolean fillLight;
    private float focusX = -1, focusY = -1;
    private boolean focusLocked;
    private boolean audioActive;
    private float audioLevel;
    private int audioAnchorBottom;

    public CameraOverlayView(Context context) { this(context, null); }
    public CameraOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dashed.setStyle(Paint.Style.STROKE);
        dashed.setStrokeWidth(dp(1));
        dashed.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(5)}, 0));
        textPaint.setTextSize(dp(11));
        textPaint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
    }

    void setGrid(boolean enabled) { if (grid != enabled) { grid = enabled; invalidate(); } }
    void setLevel(boolean enabled) { if (level != enabled) { level = enabled; invalidate(); } }
    void setRollDegrees(float degrees) {
        if (Math.abs(rollDegrees - degrees) > 0.3f) { rollDegrees = degrees; if (level) invalidate(); }
    }
    void setSafeZone(int mode) { if (safeZone != mode) { safeZone = mode; invalidate(); } }
    void setFillLight(boolean enabled) { if (fillLight != enabled) { fillLight = enabled; invalidate(); } }
    void showFocus(float x, float y, boolean locked) { focusX = x; focusY = y; focusLocked = locked; invalidate(); }
    void setFocusLocked(boolean locked) { focusLocked = locked; invalidate(); }
    void clearFocusReticle() { focusX = -1; focusY = -1; focusLocked = false; invalidate(); }
    void setAudioAnchorBottom(int bottomY) { if (audioAnchorBottom != bottomY) { audioAnchorBottom = bottomY; invalidate(); } }
    void setAudio(boolean active, float normalized) {
        audioActive = active;
        audioLevel = Math.max(0f, Math.min(1f, normalized));
        invalidate();
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (fillLight) {
            paint.setStyle(Paint.Style.STROKE);
            float border = dp(24);
            paint.setStrokeWidth(border);
            paint.setColor(0xE8FFF6E8);
            canvas.drawRect(border / 2f, border / 2f, w - border / 2f, h - border / 2f, paint);
        }

        if (grid) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0x55F4F1EA);
            canvas.drawLine(w / 3f, 0, w / 3f, h, paint);
            canvas.drawLine(2f * w / 3f, 0, 2f * w / 3f, h, paint);
            canvas.drawLine(0, h / 3f, w, h / 3f, paint);
            canvas.drawLine(0, 2f * h / 3f, w, 2f * h / 3f, paint);
        }

        if (safeZone == PrompterSettings.SAFE_9_16) {
            drawSafe9x16(canvas, w, h);
        } else if (safeZone == PrompterSettings.SAFE_16_9) {
            drawSafe16x9(canvas, w, h);
        }

        if (level) drawHorizon(canvas, w, h);
        if (focusX >= 0 && focusY >= 0) drawFocus(canvas);
        if (audioActive) drawAudioMeter(canvas);
    }

    private void drawSafe9x16(Canvas canvas, int w, int h) {
        float targetRatio = 9f / 16f;
        float frameW = Math.min(w, h * targetRatio);
        float frameH = frameW / targetRatio;
        float left = (w - frameW) / 2f, top = (h - frameH) / 2f;
        float right = left + frameW, bottom = top + frameH;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x70141310);
        if (left > 1) { canvas.drawRect(0, 0, left, h, paint); canvas.drawRect(right, 0, w, h, paint); }
        if (top > 1) { canvas.drawRect(left, 0, right, top, paint); canvas.drawRect(left, bottom, right, h, paint); }
        dashed.setColor(0xAAE5B567);
        canvas.drawRect(left + dp(8), top + frameH * 0.12f, right - frameW * 0.16f, bottom - frameH * 0.22f, dashed);
        textPaint.setColor(0xDDE5B567);
        canvas.drawText("9:16 safe", left + dp(12), top + frameH * 0.12f + dp(14), textPaint);
    }

    private void drawSafe16x9(Canvas canvas, int w, int h) {
        float targetRatio = 16f / 9f;
        float frameH = Math.min(h, w / targetRatio);
        float frameW = frameH * targetRatio;
        float left = (w - frameW) / 2f, top = (h - frameH) / 2f;
        float right = left + frameW, bottom = top + frameH;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x88141310);
        if (top > 1) { canvas.drawRect(0, 0, w, top, paint); canvas.drawRect(0, bottom, w, h, paint); }
        if (left > 1) { canvas.drawRect(0, top, left, bottom, paint); canvas.drawRect(right, top, w, bottom, paint); }
        dashed.setColor(0xAAA9D9B6);
        canvas.drawRect(left + dp(1), top + dp(1), right - dp(1), bottom - dp(1), dashed);
        textPaint.setColor(0xDDA9D9B6);
        canvas.drawText("16:9", left + dp(10), top + dp(16), textPaint);
    }

    private void drawHorizon(Canvas canvas, int w, int h) {
        float cx = w / 2f, cy = h / 2f;
        float snapped = Math.abs(rollDegrees);
        boolean isLevel = snapped <= 1.5f || Math.abs(snapped - 90f) <= 1.5f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(isLevel ? 2f : 1.5f));
        paint.setColor(isLevel ? 0xEEA9D9B6 : 0xCCF4F1EA);
        canvas.save();
        canvas.rotate(-rollDegrees, cx, cy);
        canvas.drawLine(cx - dp(44), cy, cx - dp(12), cy, paint);
        canvas.drawLine(cx + dp(12), cy, cx + dp(44), cy, paint);
        canvas.restore();
        paint.setColor(0x66F4F1EA);
        canvas.drawLine(cx - dp(6), cy, cx + dp(6), cy, paint);
    }

    private void drawFocus(Canvas canvas) {
        float r = dp(28);
        int color = focusLocked ? 0xFFE5B567 : 0xFFF4F1EA;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(color);
        rect.set(focusX - r, focusY - r, focusX + r, focusY + r);
        canvas.drawRoundRect(rect, dp(10), dp(10), paint);
        if (focusLocked) {
            textPaint.setColor(color);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("AE/AF LOCK", focusX, focusY + r + dp(14), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }
    }

    private void drawAudioMeter(Canvas canvas) {
        float barW = dp(6), barH = dp(12), gap = dp(3);
        int segments = 10;
        float bgH = barH + dp(10);
        float left = dp(16);
        float top = (audioAnchorBottom > 0 ? audioAnchorBottom : getHeight()) - bgH - dp(8);
        float bgW = segments * (barW + gap) + dp(12);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xB8141310);
        rect.set(left, top, left + bgW, top + barH + dp(10));
        canvas.drawRoundRect(rect, dp(8), dp(8), paint);
        int lit = Math.round(audioLevel * segments);
        for (int i = 0; i < segments; i++) {
            float sx = left + dp(6) + i * (barW + gap);
            float sy = top + dp(5);
            if (i < lit) {
                paint.setColor(i >= 8 ? 0xFFD93829 : i >= 6 ? 0xFFE5B567 : 0xFFA9D9B6);
            } else {
                paint.setColor(0x40F4F1EA);
            }
            rect.set(sx, sy, sx + barW, sy + barH);
            canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        }
    }
}
