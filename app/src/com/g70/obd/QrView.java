package com.g70.obd;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Draws a QR code with the white border that phones need. */
final class QrView extends View {
    private final boolean[][] q;
    private final Paint dark = new Paint();

    QrView(Context c, String text) throws java.io.UnsupportedEncodingException { super(c); q = Qr.make(text.getBytes("UTF-8"), -1); }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(0xffffffff);
        int n = q.length + 8, s = Math.min(getWidth(), getHeight()) / n, x0 = (getWidth() - s * q.length) / 2, y0 = (getHeight() - s * q.length) / 2;
        dark.setColor(0xff000000);
        for (int y = 0; y < q.length; y++) for (int x = 0; x < q.length; x++) if (q[y][x]) c.drawRect(x0 + x * s, y0 + y * s, x0 + (x + 1) * s, y0 + (y + 1) * s, dark);
    }
}
