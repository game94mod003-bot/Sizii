package com.abulix.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** 30-day usage bars. Bars grow with a staggered animation whenever new data is set. */
public class BarsView extends View {
    private long[] down = new long[30], up = new long[30];
    private float grow;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public BarsView(Context c) {
        super(c);
    }

    public void setData(long[] downBytes, long[] upBytes) {
        down = downBytes;
        up = upBytes;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(1100);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(v -> {
            grow = (Float) v.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    @Override protected void onDraw(Canvas c) {
        int n = down.length;
        float w = getWidth(), h = getHeight();
        long max = 1;
        for (int i = 0; i < n; i++) max = Math.max(max, down[i] + up[i]);
        float slot = w / n, bw = slot * 0.62f;
        for (int i = 0; i < n; i++) {
            float local = Math.max(0f, Math.min(1f, grow * (1f + n * 0.03f) - i * 0.03f));
            float total = (down[i] + up[i]) / (float) max * (h - 6) * local;
            float x = i * slot + (slot - bw) / 2f;
            boolean today = i == n - 1;
            float top = h - Math.max(total, 3f);
            r.set(x, top, x + bw, h);
            p.setShader(new LinearGradient(0, top, 0, h, today ? Fx.GREEN : Fx.CYAN, Fx.VIOLET, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, bw / 2f, bw / 2f, p);
        }
        p.setShader(null);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Fx.dpi(getContext(), 90));
    }
}
