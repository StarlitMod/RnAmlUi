package dev.rnaml.ui;

import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

final class WindowCompat {
    static Rect safe(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) return Api30.safe(insets);
        Rect r = new Rect(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        if (Build.VERSION.SDK_INT >= 28) Api28.cutout(insets, r);
        return r;
    }

    private static class Api30 {
        static Rect safe(WindowInsets i) {
            android.graphics.Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.mandatorySystemGestures() | WindowInsets.Type.ime());
            return new Rect(s.left, s.top, s.right, s.bottom);
        }
    }

    private static class Api28 {
        static void cutout(WindowInsets i, Rect r) {
            android.view.DisplayCutout c = i.getDisplayCutout();
            if (c != null) r.set(Math.max(r.left, c.getSafeInsetLeft()), Math.max(r.top, c.getSafeInsetTop()),
                    Math.max(r.right, c.getSafeInsetRight()), Math.max(r.bottom, c.getSafeInsetBottom()));
        }
    }

    static void describe(View v, String label) {
        v.setContentDescription(label);
        if (Build.VERSION.SDK_INT >= 26) v.setTooltipText(label);
    }

    static void reveal(View v) {
        if (Build.VERSION.SDK_INT >= 26 && !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        v.setAlpha(0.4f);
        v.animate().alpha(1f).setDuration(140).start();
    }
}
