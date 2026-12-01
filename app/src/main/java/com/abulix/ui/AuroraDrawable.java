package com.abulix.ui;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/** Slowly drifting colour blobs + twinkling stars on a deep-space gradient. */
public class AuroraDrawable extends Drawable implements Animatable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator anim;
    private float t;
    private float energy; // 0..1, speeds up the aurora with traffic
    private final boolean slow;
    private int skip;

    private static final int[] COLS = {Fx.VIOLET, Fx.CYAN, Fx.PINK};
    private final float[] sx = new float[36], sy = new float[36], sp = new float[36];

    public AuroraDrawable(boolean lowPower) {
        slow = lowPower;
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < sx.length; i++) {
            sx[i] = r.nextFloat();
            sy[i] = r.nextFloat();
            sp[i] = 0.5f + r.nextFloat() * 2f;
        }
    }

    public void setEnergy(float e) {
        energy = Math.max(0f, Math.min(1f, e));
    }

    @Override
    public void draw(Canvas c) {
        int w = getBounds().width(), h = getBounds().height();
        if (w <= 0 || h <= 0) return;
        paint.setShader(new LinearGradient(0, 0, 0, h, Fx.BG1, Fx.BG0, Shader.TileMode.CLAMP));
        c.drawRect(getBounds(), paint);
        float base = t * (float) (Math.PI * 2);
        for (int i = 0; i < 3; i++) {
            float ph = base * (1f + energy * 1.5f) + i * 2.1f;
            float cx = w * (0.5f + 0.42f * (float) Math.sin(ph * (0.6f + i * 0.17f)));
            float cy = h * (0.22f + 0.2f * i + 0.10f * (float) Math.cos(ph * (0.8f + i * 0.11f)));
            float rad = Math.max(w, h) * (0.42f + 0.06f * (float) Math.sin(ph + i) + 0.08f * energy);
            int col = COLS[i];
            int a = (int) (70 + 60 * energy);
            paint.setShader(new RadialGradient(cx, cy, rad,
                    (col & 0x00FFFFFF) | (a << 24), col & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rad, paint);
        }
        paint.setShader(null);
        for (int i = 0; i < sx.length; i++) {
            float tw = 0.5f + 0.5f * (float) Math.sin(base * 6f * sp[i] + i);
            star.setColor(0xFFFFFFFF);
            star.setAlpha((int) (30 + 150 * tw));
            c.drawCircle(sx[i] * w, sy[i] * h, 1.2f + 1.2f * tw, star);
        }
    }

    @Override public void start() {
        if (anim != null && anim.isRunning()) return;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(slow ? 90000 : 60000);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            t = (Float) a.getAnimatedValue();
            if (slow && (++skip & 1) == 1) return; // half the frames in battery saver
            invalidateSelf();
        });
        anim.start();
    }

    @Override public void stop() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override public boolean isRunning() { return anim != null && anim.isRunning(); }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter colorFilter) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
