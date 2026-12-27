package com.g70.obd;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;

/** Shows a warning over whatever is on screen for a few seconds. Only root or the system may send one. */
public class AlertReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String s = i.getStringExtra("text");
        if (s == null) return;
        float d = c.getResources().getDisplayMetrics().density;
        TextView t = new TextView(c);
        Look.load(c);
        t.setText(Look.units(s));
        t.setTextSize(22);
        t.setTextColor(0xffffffff);
        t.setMaxWidth(Math.round(820 * d));
        t.setPadding(Math.round(22 * d), Math.round(14 * d), Math.round(22 * d), Math.round(14 * d));
        t.setBackgroundColor(i.getIntExtra("level", 1) >= Rules.STOP ? 0xf0b3261e : 0xf08a5a00);
        Toast o = new Toast(c.getApplicationContext());
        o.setView(t);
        o.setDuration(Toast.LENGTH_LONG);
        o.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, Math.round(16 * d));
        o.show();
    }
}
