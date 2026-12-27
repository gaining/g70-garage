package com.g70.obd;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/** A round gauge: coloured arc, red zone, peak mark, number in the middle. */
final class Dial extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final String name, unit;
    private String format = "%.0f";
    private final double min, max, cold, hot;
    private String also;
    private double factor, offset;
    private double value = Double.NaN, peak = Double.NaN, shown = Double.NaN;

    Dial(Context c, String name, String unit, double min, double max, double cold, double hot) {
        super(c);
        this.name = name; this.unit = unit; this.min = min; this.max = max; this.cold = cold; this.hot = hot;
    }

    Dial decimals() { format = "%.1f"; return this; }

    /** Also shows the same reading in another measure. */
    Dial also(String format, double factor) { also = format; this.factor = factor; return this; }

    Dial fahrenheit() { offset = 32; return also("%.0f °F", 1.8); }

    void set(double v, double pk) {
        if (same(v, value) && same(pk, peak) && same(shown, v)) return;
        value = v; peak = pk;
        shown = Double.isNaN(v) || Double.isNaN(shown) ? v : Math.abs(v - shown) < (max - min) / 400 ? v : shown + (v - shown) * 0.5;
        invalidate();
    }

    private static boolean same(double a, double b) { return Double.compare(a, b) == 0; }
    private float at(double v) { return (float) (Math.max(0, Math.min(1, (v - min) / (max - min))) * 270); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), s = Math.min(w, h), k = s * 0.075f, r = s / 2 - k, x = w / 2, y = h / 2;
        box.set(x - r, y - r, x + r, y + r);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(k);
        p.setColor(Look.TRACK);
        c.drawArc(box, 135, 270, false, p);
        p.setColor(Look.HOT);
        c.drawArc(box, 135 + at(hot), 270 - at(hot), false, p);
        if (!Double.isNaN(shown)) {
            p.setColor(value >= hot ? Look.RED : value < cold ? Look.COLD : Look.ACCENT);
            float from = at(0), to = at(shown);                 // below zero it fills the other way
            c.drawArc(box, 135 + Math.min(from, to), Math.max(1, Math.abs(to - from)), false, p);
        }
        if (!Double.isNaN(peak)) { p.setColor(Look.TEXT); c.drawArc(box, 134 + at(peak), 2, false, p); }
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Look.TEXT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(s * 0.21f);
        c.drawText(Double.isNaN(value) ? "--" : String.format(Locale.US, format, value), x, y + s * 0.06f, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setColor(Look.DIM);
        p.setTextSize(s * 0.075f);
        c.drawText(unit, x, y + s * 0.17f, p);
        c.drawText(name, x, y - s * 0.19f, p);
        if (!Double.isNaN(peak)) c.drawText("peak " + String.format(Locale.US, format, peak) + (also != null ? " / " + String.format(Locale.US, format, peak * factor + offset) : ""), x, y + r * 0.98f, p);
        if (also != null) {
            p.setColor(Look.TEXT);
            p.setTextSize(s * 0.095f);
            c.drawText(Double.isNaN(value) ? "--" : String.format(Locale.US, also, value * factor + offset), x, y + s * 0.285f, p);
        }
    }
}
