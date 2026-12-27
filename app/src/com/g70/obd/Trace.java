package com.g70.obd;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** The last 30 seconds of one reading as a line, with a mark at zero. */
final class Trace extends View {
    private static final int N = 300;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final double[] v = new double[N];
    private final double min, max;
    private final int step;
    private final String name;
    private int next;

    Trace(Context c, String name, double min, double max, int step) {
        super(c);
        this.name = name; this.min = min; this.max = max; this.step = step;
        java.util.Arrays.fill(v, Double.NaN);
    }

    void add(double x) { v[next] = x; next = (next + 1) % N; invalidate(); }

    private float y(double x, float top, float h) { return (float) (top + h - (Math.max(min, Math.min(max, x)) - min) / (max - min) * h); }

    @Override protected void onDraw(Canvas c) {
        float text = getHeight() * 0.075f, left = text * 2.6f, top = text * 2, w = getWidth() - left - text, h = getHeight() - top - text * 1.6f;
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(text);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Look.DIM);
        c.drawText(name, left + w / 2, text * 1.1f, p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setStrokeWidth(2);
        for (double g = Math.ceil(min / step) * step; g <= max; g += step) {
            float y = y(g, top, h);
            p.setColor(g == 0 ? Look.DIM : Look.TRACK);
            c.drawLine(left, y, left + w, y, p);
            p.setColor(Look.DIM);
            c.drawText(String.valueOf((int) g), left - text * 0.4f, y + text * 0.35f, p);
        }
        path.reset();
        boolean pen = false;
        for (int i = 0; i < N; i++) {
            double x = v[(next + i) % N];
            if (Double.isNaN(x)) { pen = false; continue; }
            float px = left + w * i / (N - 1), py = y(x, top, h);
            if (pen) path.lineTo(px, py); else path.moveTo(px, py);
            pen = true;
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5);
        p.setColor(Look.ACCENT);
        c.drawPath(path, p);
    }
}
