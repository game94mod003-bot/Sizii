package com.abulix.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * The big animated connection orb: breathing glow, expanding sonar waves, orbiting
 * satellites and two live arcs (download = cyan, upload = pink) that react to real speed.
 */
public class OrbView extends View {
    public static final int OFF = 0, CONNECTING = 1, ON = 2;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private ValueAnimator clock;
    private float t;                 // 0..1 loops every 6 s
    private int state = OFF;
    private float stateBlend;        // 0 = off colours, 1 = on colours (animated)
    private float down, up;          // smoothed 0..1 intensity
    private float downTarget, upTarget;
    private final boolean slow;
    private int skip;
    private float pressed;
    private String centerTop = "", centerBottom = "";
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    public OrbView(Context c) {
        super(c);
        slow = Fx.lowPower(c);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Fx.TEXT);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    public void setState(int s) {
        if (state == s) return;
        state = s;
        ValueAnimator a = ValueAnimator.ofFloat(stateBlend, s == ON ? 1f : 0f);
        a.setDuration(700);
        a.addUpdateListener(v -> stateBlend = (Float) v.getAnimatedValue());
        a.start();
        // little "pop" so a state change feels alive
        animate().scaleX(1.08f).scaleY(1.08f).setDuration(160).withEndAction(
                () -> animate().scaleX(1f).scaleY(1f).setDuration(380)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start()).start();
    }

    /** speeds in bytes/sec; mapped logarithmically so both 20 KB/s and 20 MB/s are visible. */
    public void setSpeeds(double downBps, double upBps) {
        downTarget = norm(downBps);
        upTarget = norm(upBps);
    }

    private static float norm(double bps) {
        if (bps <= 1) return 0f;
        double v = (Math.log10(bps) - 2.5) / 5.0; // 300 B/s -> 0, ~30 MB/s -> 1
        return (float) Math.max(0, Math.min(1, v));
    }

    public void setCenterText(String top, String bottom) {
        centerTop = top;
        centerBottom = bottom;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startClock();
    }

    @Override protected void onDetachedFromWindow() {
        stopClock();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v == VISIBLE) startClock(); else stopClock();
    }

    private void startClock() {
        if (clock != null) return;
        clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration(6000);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            t = (Float) a.getAnimatedValue();
            down += (downTarget - down) * 0.12f;
            up += (upTarget - up) * 0.12f;
            if (slow && (++skip & 1) == 1) return;
            invalidate();
        });
        clock.start();
    }

    private void stopClock() {
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
    }

    private static int mix(int a, int b, float f) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * f) << 16) | ((int) (ag + (bg - ag) * f) << 8) | (int) (ab + (bb - ab) * f);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) * 0.30f;
        float tau = (float) (Math.PI * 2);
        int off = Fx.MUTED, on = Fx.GREEN;
        int main = state == CONNECTING ? Fx.AMBER : mix(off, on, stateBlend);
        if (state == OFF) main = mix(Fx.VIOLET, Fx.MUTED, 0.5f);
        float breathe = 0.5f + 0.5f * (float) Math.sin(t * tau * (state == CONNECTING ? 3 : 1));

        // 1) outer glow
        float glowR = r * (2.0f + 0.25f * breathe + 0.3f * Math.max(down, up));
        p.setShader(new RadialGradient(cx, cy, glowR, (main & 0x00FFFFFF) | 0x66000000,
                main & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, glowR, p);
        p.setShader(null);

        // 2) sonar waves (3 staggered, faster when connecting)
        p.setStyle(Paint.Style.STROKE);
        int waves = state == OFF ? 1 : 3;
        for (int i = 0; i < waves; i++) {
            float f = (t * (state == CONNECTING ? 2f : 1f) + i / 3f) % 1f;
            p.setStrokeWidth(Fx.dp(getContext(), 2f) * (1f - f) + 1f);
            p.setColor(main);
            p.setAlpha((int) (150 * (1f - f)));
            c.drawCircle(cx, cy, r * (1.05f + 0.95f * f), p);
        }

        // 3) live speed arcs
        float arcR = r * 1.32f;
        rect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Fx.dp(getContext(), 5f));
        p.setColor(Fx.MUTED);
        p.setAlpha(40);
        c.drawArc(rect, 0, 360, false, p);
        if (state == ON) {
            p.setColor(Fx.CYAN);
            p.setAlpha(255);
            c.drawArc(rect, 135, 120f * Math.max(0.04f, down), false, p);
            p.setColor(Fx.PINK);
            c.drawArc(rect, 45, -120f * Math.max(0.04f, up), false, p);
        } else if (state == CONNECTING) {
            p.setColor(Fx.AMBER);
            p.setAlpha(255);
            c.drawArc(rect, t * 360f * 2f, 100, false, p);
            c.drawArc(rect, t * 360f * 2f + 180f, 100, false, p);
        }
        p.setAlpha(255);

        // 3b) data streams: dots flowing in (download) and out (upload)
        if (state == ON) {
            p.setStyle(Paint.Style.FILL);
            int n = 6 + (int) (14 * Math.max(down, up));
            for (int i = 0; i < n; i++) {
                boolean in = i % 2 == 0;
                float f = (t * (in ? 2f : 2.6f) + i * 0.137f) % 1f;
                float ang = tau * ((i * 0.618f) % 1f);
                float rad = in ? r * (2.3f - 1.3f * f) : r * (1.0f + 1.3f * f);
                p.setColor(in ? Fx.CYAN : Fx.PINK);
                p.setAlpha((int) (200 * (in ? f : 1f - f)));
                c.drawCircle(cx + (float) Math.cos(ang) * rad, cy + (float) Math.sin(ang) * rad,
                        Fx.dp(getContext(), 2.2f), p);
            }
            p.setAlpha(255);
        }

        // 4) orbiting satellites
        p.setStyle(Paint.Style.FILL);
        int sats = state == OFF ? 2 : 5;
        for (int i = 0; i < sats; i++) {
            float ang = tau * (t * (i % 2 == 0 ? 1f : -1.4f) * (state == CONNECTING ? 3f : 1f) + i / (float) sats);
            float orbit = r * (1.55f + 0.18f * (i % 3));
            float sx = cx + orbit * (float) Math.cos(ang);
            float sy = cy + orbit * (float) Math.sin(ang) * 0.92f;
            p.setColor(i % 2 == 0 ? Fx.CYAN : Fx.VIOLET);
            p.setAlpha(state == OFF ? 110 : 230);
            c.drawCircle(sx, sy, Fx.dp(getContext(), i % 2 == 0 ? 3.2f : 2.2f), p);
        }
        p.setAlpha(255);

        // 5) the orb body
        float rr = r * (1f + 0.03f * breathe) * (1f - 0.04f * pressed);
        p.setShader(new RadialGradient(cx - rr * 0.3f, cy - rr * 0.35f, rr * 1.4f,
                new int[]{mix(main, 0xFFFFFFFF, 0.55f), main, mix(main, Fx.BG0, 0.75f)},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rr, p);
        p.setShader(null);

        // rotating specular ring
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Fx.dp(getContext(), 2.5f));
        p.setShader(new SweepGradient(cx, cy, new int[]{0x00FFFFFF, 0xCCFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.15f, 0.4f}));
        c.save();
        c.rotate(t * 360f * (state == CONNECTING ? 3 : 1), cx, cy);
        c.drawCircle(cx, cy, rr - Fx.dp(getContext(), 3), p);
        c.restore();
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);

        // 6) text inside the orb
        text.setTextSize(Fx.dp(getContext(), 22));
        text.setFakeBoldText(true);
        c.drawText(centerTop, cx, cy + Fx.dp(getContext(), 2), text);
        text.setTextSize(Fx.dp(getContext(), 11));
        text.setFakeBoldText(false);
        text.setAlpha(210);
        c.drawText(centerBottom, cx, cy + Fx.dp(getContext(), 22), text);
        text.setAlpha(255);
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, Math.min(w, Fx.dpi(getContext(), 270)));
    }
}
