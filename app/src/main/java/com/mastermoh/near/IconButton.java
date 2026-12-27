package com.mastermoh.near;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import androidx.appcompat.widget.AppCompatButton;

/** Small, consistently drawn controls with full 48 dp touch targets and spoken labels. */
final class IconButton extends AppCompatButton {
    enum Icon { PLAY, PAUSE, RESTART, SETTINGS, CLOSE, MINUS, PLUS, BACK, FLIP, VIDEO, RETAKE, GRID, LIGHT, SECTIONS }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path playPath = new Path();
    private Icon icon;
    private boolean active;

    public IconButton(Context context) { this(context, Icon.PLAY, "Play script"); }
    IconButton(Context context, Icon icon, String description) {
        super(context);
        this.icon = icon;
        playPath.moveTo(-5, -9); playPath.lineTo(9, 0); playPath.lineTo(-5, 9); playPath.close();
        setContentDescription(description);
        setMinWidth(0); setMinimumWidth(0); setMinHeight(0); setMinimumHeight(0);
        setPadding(0, 0, 0, 0);
        GradientDrawable base = new GradientDrawable(); base.setColor(Color.TRANSPARENT); base.setCornerRadius(dp(12));
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x33A9D9B6), base, null));
    }
    void icon(Icon value, String label) { icon = value; setContentDescription(label); invalidate(); }
    void active(boolean value) { if (active != value) { active = value; invalidate(); } }
    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save(); canvas.translate(getWidth() / 2f, getHeight() / 2f); canvas.scale(dp(1), dp(1));
        paint.setColor(active ? 0xFFE5B567 : 0xFFF2EFE8);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        switch (icon) {
            case BACK: canvas.drawLine(8, 0, -8, 0, paint); canvas.drawLine(-8, 0, -1, -7, paint); canvas.drawLine(-8, 0, -1, 7, paint); break;
            case VIDEO:
                canvas.drawRoundRect(-10, -7, 4, 7, 2, 2, paint); canvas.drawLine(4, -3, 10, -7, paint);
                canvas.drawLine(10, -7, 10, 7, paint); canvas.drawLine(10, 7, 4, 3, paint); break;
            case FLIP:
                canvas.drawArc(-9, -9, 9, 9, -140, 125, false, paint); canvas.drawArc(-9, -9, 9, 9, 40, 125, false, paint);
                canvas.drawLine(9, -8, 9, 0, paint); canvas.drawLine(9, 0, 2, -1, paint);
                canvas.drawLine(-9, 8, -9, 0, paint); canvas.drawLine(-9, 0, -2, 1, paint); break;
            case PLAY:
                paint.setStyle(Paint.Style.FILL); canvas.drawPath(playPath, paint); break;
            case PAUSE:
                paint.setStyle(Paint.Style.FILL); canvas.drawRoundRect(-7, -9, -2, 9, 1, 1, paint); canvas.drawRoundRect(2, -9, 7, 9, 1, 1, paint); break;
            case CLOSE: canvas.drawLine(-6, -6, 6, 6, paint); canvas.drawLine(-6, 6, 6, -6, paint); break;
            case PLUS: canvas.drawLine(0, -7, 0, 7, paint); canvas.drawLine(-7, 0, 7, 0, paint); break;
            case MINUS: canvas.drawLine(-7, 0, 7, 0, paint); break;
            case RESTART:
                canvas.drawArc(-8, -8, 8, 8, -80, 285, false, paint); canvas.drawLine(-8, -8, -8, -1, paint); canvas.drawLine(-8, -1, -1, -1, paint); break;
            case RETAKE:
                canvas.drawArc(-8, -8, 8, 8, -60, 270, false, paint); canvas.drawLine(-8, -7, -8, -1, paint); canvas.drawLine(-8, -1, -2, -1, paint);
                paint.setStyle(Paint.Style.FILL); canvas.drawCircle(0, 0, 2.2f, paint); break;
            case SETTINGS:
                canvas.drawLine(-9, -6, 9, -6, paint); canvas.drawLine(-9, 6, 9, 6, paint);
                paint.setStyle(Paint.Style.FILL); canvas.drawCircle(-3, -6, 3, paint); canvas.drawCircle(4, 6, 3, paint); break;
            case GRID:
                canvas.drawLine(-3, -9, -3, 9, paint); canvas.drawLine(3, -9, 3, 9, paint);
                canvas.drawLine(-9, -3, 9, -3, paint); canvas.drawLine(-9, 3, 9, 3, paint); break;
            case LIGHT:
                canvas.drawCircle(0, 0, 4.5f, paint);
                for (int a = 0; a < 360; a += 45) {
                    double r = Math.toRadians(a);
                    canvas.drawLine((float) (Math.cos(r) * 7.5), (float) (Math.sin(r) * 7.5), (float) (Math.cos(r) * 10), (float) (Math.sin(r) * 10), paint);
                }
                break;
            case SECTIONS:
                canvas.drawLine(-8, -6, 8, -6, paint); canvas.drawLine(-8, 0, 5, 0, paint); canvas.drawLine(-8, 6, 8, 6, paint); break;
        }
        canvas.restore();
    }
}
