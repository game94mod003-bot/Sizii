package com.abulix.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** Smooth live area chart: download (cyan) and upload (pink), last 60 samples. */
public class SpeedGraphView extends View {
    private static final int N = 60;
    private final float[] dn = new float[N], upv = new float[N];
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float shown = 1f; // smoothed y max

    public SpeedGraphView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Fx.dp(c, 2.2f));
        line.setStrokeCap(Paint.Cap.ROUND);
        grid.setColor(0x22FFFFFF);
        grid.setStrokeWidth(1f);
    }

    public void push(double downBps, double upBps) {
        System.arraycopy(dn, 1, dn, 0, N - 1);
        System.arraycopy(upv, 1, upv, 0, N - 1);
        dn[N - 1] = (float) downBps;
        upv[N - 1] = (float) upBps;
        invalidate();
    }

    public void clear() {
        java.util.Arrays.fill(dn, 0);
        java.util.Arrays.fill(upv, 0);
        invalidate();
    }

    private void series(Canvas c, float[] d, int color, float max, float w, float h) {
        path.reset();
        float step = w / (N - 1);
        path.moveTo(0, h);
        float px = 0, py = h - d[0] / max * h * 0.9f;
        path.lineTo(px, py);
        for (int i = 1; i < N; i++) {
            float x = i * step, y = h - d[i] / max * h * 0.9f;
            path.quadTo(px, py, (px + x) / 2f, (py + y) / 2f);
            px = x;
            py = y;
        }
        path.lineTo(px, py);
        line.setColor(color);
        c.drawPath(path, line);
        path.lineTo(w, h);
        path.close();
        fill.setShader(new LinearGradient(0, 0, 0, h, (color & 0x00FFFFFF) | 0x66000000, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawPath(path, fill);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float max = 1024f;
        for (int i = 0; i < N; i++) max = Math.max(max, Math.max(dn[i], upv[i]));
        shown += (max - shown) * 0.2f;
        for (int i = 1; i < 4; i++) c.drawLine(0, h * i / 4f, w, h * i / 4f, grid);
        series(c, upv, Fx.PINK, shown, w, h);
        series(c, dn, Fx.CYAN, shown, w, h);
        if (isShown()) postInvalidateDelayed(Fx.lowPower(getContext()) ? 250 : 120);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Fx.dpi(getContext(), 96));
    }
}
