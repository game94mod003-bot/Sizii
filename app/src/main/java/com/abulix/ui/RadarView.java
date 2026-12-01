package com.abulix.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.List;

/** Radar for the IP scanner: rotating beam, rings and a blip for every live/verified IP. */
public class RadarView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator clock;
    private float t;
    private boolean running;
    private float progress;     // 0..1
    private String center = "0%";
    private String sub = "";
    private final List<float[]> blips = new ArrayList<>(); // angle, radius01, born(t), good(0/1)
    private final boolean slow;
    private int skip;

    public RadarView(Context c) {
        super(c);
        slow = Fx.lowPower(c);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Fx.TEXT);
    }

    public void setRunning(boolean r) {
        running = r;
    }

    public void setProgress(float f, String centerText, String subText) {
        progress = f;
        center = centerText;
        sub = subText;
    }

    public synchronized void addBlip(int seed, boolean good) {
        java.util.Random r = new java.util.Random(seed * 2654435761L);
        if (blips.size() > 260) blips.remove(0);
        blips.add(new float[]{r.nextFloat() * 360f, 0.25f + r.nextFloat() * 0.7f, t, good ? 1f : 0f});
    }

    public synchronized void clearBlips() {
        blips.clear();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration(2600);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            t = (Float) a.getAnimatedValue();
            if (slow && (++skip & 1) == 1) return;
            invalidate();
        });
        clock.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (clock != null) clock.cancel();
        clock = null;
        super.onDetachedFromWindow();
    }

    @Override protected synchronized void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f, R = Math.min(w, h) / 2f - Fx.dp(getContext(), 6);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Fx.dp(getContext(), 1.2f));
        for (int i = 1; i <= 4; i++) {
            p.setColor(Fx.CYAN);
            p.setAlpha(i == 4 ? 120 : 50);
            c.drawCircle(cx, cy, R * i / 4f, p);
        }
        p.setAlpha(40);
        c.drawLine(cx - R, cy, cx + R, cy, p);
        c.drawLine(cx, cy - R, cx, cy + R, p);

        // progress ring
        p.setStrokeWidth(Fx.dp(getContext(), 4f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(Fx.GREEN);
        p.setAlpha(230);
        c.drawArc(cx - R, cy - R, cx + R, cy + R, -90, 360f * progress, false, p);

        // sweeping beam
        if (running) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(new SweepGradient(cx, cy, new int[]{0x0022E4FF, 0x0022E4FF, 0x8822E4FF}, new float[]{0f, 0.72f, 1f}));
            c.save();
            c.rotate(t * 360f, cx, cy);
            c.drawCircle(cx, cy, R - Fx.dp(getContext(), 4), p);
            c.restore();
            p.setShader(null);
        }

        // blips
        p.setStyle(Paint.Style.FILL);
        for (float[] b : blips) {
            double a = Math.toRadians(b[0]);
            float bx = cx + (float) Math.cos(a) * R * b[1];
            float by = cy + (float) Math.sin(a) * R * b[1];
            boolean good = b[3] > 0.5f;
            p.setColor(good ? Fx.GREEN : Fx.CYAN);
            float age = ((t - b[2]) + 1f) % 1f;
            p.setAlpha(good ? 255 : 120);
            c.drawCircle(bx, by, Fx.dp(getContext(), good ? 3.4f : 2f), p);
            if (good) {
                p.setAlpha((int) (140 * (1f - age)));
                c.drawCircle(bx, by, Fx.dp(getContext(), 3.4f + 12f * age), p);
            }
        }
        p.setAlpha(255);

        text.setTextSize(Fx.dp(getContext(), 34));
        text.setFakeBoldText(true);
        c.drawText(center, cx, cy + Fx.dp(getContext(), 6), text);
        text.setFakeBoldText(false);
        text.setTextSize(Fx.dp(getContext(), 12));
        text.setColor(Fx.MUTED);
        c.drawText(sub, cx, cy + Fx.dp(getContext(), 28), text);
        text.setColor(Fx.TEXT);
    }

    @Override protected void onMeasure(int w, int h) {
        int s = Math.min(MeasureSpec.getSize(w), Fx.dpi(getContext(), 280));
        setMeasuredDimension(MeasureSpec.getSize(w), s);
    }
}
