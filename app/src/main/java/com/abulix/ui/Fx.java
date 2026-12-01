package com.abulix.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.PowerManager;
import android.util.TypedValue;
import android.view.View;

import java.util.Locale;

/** Shared look & feel helpers for the Abulix UI (colors, dp, formatting). */
public final class Fx {
    private Fx() {}

    public static final int BG0 = Color.parseColor("#060A18");
    public static final int BG1 = Color.parseColor("#0B1230");
    public static final int CARD = Color.parseColor("#14193A");
    public static final int CARD_STROKE = Color.parseColor("#2A3170");
    public static final int CYAN = Color.parseColor("#22E4FF");
    public static final int VIOLET = Color.parseColor("#8B5CF6");
    public static final int PINK = Color.parseColor("#FF3D81");
    public static final int GREEN = Color.parseColor("#2CFF9A");
    public static final int AMBER = Color.parseColor("#FFB020");
    public static final int TEXT = Color.parseColor("#EAF0FF");
    public static final int MUTED = Color.parseColor("#8E9BCB");

    public static float dp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    public static int dpi(Context c, float v) {
        return Math.round(dp(c, v));
    }

    /** True when the device is in battery saver: animations then run at a lower frame rate. */
    public static boolean lowPower(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
                return pm != null && pm.isPowerSaveMode();
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static GradientDrawable card(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dpi(c, 1)), stroke);
        return g;
    }

    public static GradientDrawable gradientButton(Context c, int from, int to, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{from, to});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static void bold(android.widget.TextView t) {
        t.setTypeface(Typeface.DEFAULT_BOLD);
    }

    public static String bytes(long b) {
        if (b < 1024) return b + " B";
        double kb = b / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    public static String rate(double bytesPerSec) {
        if (bytesPerSec < 1024) return String.format(Locale.US, "%.0f B/s", bytesPerSec);
        double kb = bytesPerSec / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB/s", kb);
        return String.format(Locale.US, "%.2f MB/s", kb / 1024.0);
    }

    public static void fadeIn(View v, long delay) {
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 18));
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(450)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
}
