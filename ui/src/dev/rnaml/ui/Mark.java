package dev.rnaml.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

// 使用同一套 24 单位画布；圆钮缩小时不缩小真实点击范围。
final class Mark extends View {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Palette colors;
    private final boolean close;
    int diameter;
    Mark(Palette p, boolean close, String label) {
        super(p.context);
        this.close = close;
        colors = p;
        setFocusable(true);
        setClickable(true);
        setMinimumWidth(p.dp(48));
        setMinimumHeight(p.dp(48));
        WindowCompat.describe(this, label);
        pen.setStrokeCap(Paint.Cap.ROUND);
        if (close) setBackground(p.ripple(p.container, 28));
    }
    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Button");
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float x = getWidth()/2f, y = getHeight()/2f;
        if (!close) {
            pen.setColor(isPressed() ? colors.selected : colors.primary);
            canvas.drawCircle(x, y, diameter/2f, pen);
        }
        float s = (close ? colors.dp(22) : diameter*0.54f) / 24f;
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(s,s);
        pen.setColor(close || isPressed() ? colors.ink : colors.onPrimary);
        pen.setStrokeWidth(2.4f);
        if (close) {
            canvas.drawLine(-6,-6,6,6,pen);
            canvas.drawLine(-6,6,6,-6,pen);
        } else {
            for (int i=0; i<3; i++) {
                float t = (i-1)*7;
                canvas.drawLine(-9,t,9,t,pen);
                canvas.drawCircle(i == 1 ? 4 : -4,t,3.2f,pen);
            }
        }
        canvas.restore();
    }
    @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
}
