package dev.rnaml.ui;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.ContextThemeWrapper;

/** 只用框架主题作为系统控件的起点。所有画面都有自己的颜色和尺寸。 */
public final class Palette {
    public final boolean dark;
    public final int surface, container, ink, muted, primary, onPrimary, selected, outline;
    public final Context context;
    final float scale;
    public final float font;
    private final float rounding;

    Palette(Context base, boolean dark, int accent, float scale, float font) {
        this(base, dark, accent, scale, font, 1f);
    }

    public Palette(Context base, boolean dark, int accent, float scale, float font, float rounding) {
        this.rounding = rounding;
        this.dark = dark;
        this.scale = scale;
        this.font = font;
        int style = dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar;
        context = new ContextThemeWrapper(base, style) {
            private Resources.Theme isolated;
            @Override public Resources.Theme getTheme() {
                if (isolated == null) {
                    isolated = getResources().newTheme();
                    isolated.applyStyle(style, true);
                }
                return isolated;
            }
        };
        surface = dark ? 0xff171c24 : 0xfff7f9ff;
        container = dark ? 0xff252c37 : 0xffe8edf6;
        ink = dark ? 0xffeef2fa : 0xff151d28;
        muted = dark ? 0xffb9c4d6 : 0xff46556b;
        outline = dark ? 0xff8793a5 : 0xff68778b;
        primary = dark ? new int[]{0xffa7c8ff,0xff6cdfc9,0xffffb1cb}[accent]
                       : new int[]{0xff214f9d,0xff00695d,0xff93345d}[accent];
        onPrimary = dark ? 0xff102337 : 0xffffffff;
        selected = dark ? new int[]{0xff28436c,0xff154c45,0xff622941}[accent]
                        : new int[]{0xffd7e5ff,0xffb6f2e6,0xffffd9e6}[accent];
    }

    public int dp(int n) { return Math.round(n * context.getResources().getDisplayMetrics().density); }
    public int unit(int n) { return Math.round(dp(n) * scale); }
    public GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(unit(radius) * rounding);
        return d;
    }
    RippleDrawable ripple(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x33ffffff : 0x221a2638),
                round(color, radius), round(0xffffffff, radius));
    }
}
