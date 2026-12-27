package com.g70.obd;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;

/** Colours that match the NEMESIS app, light and dark. Automatic is dark when the head unit says night, and also in the
 * evening by the clock, because some head units always say day. */
final class Look {
    static final int AUTO = 0, LIGHT = 1, DARK = 2;
    static int BG, EDGE, TEXT, DIM, ACCENT, RED, AMBER, GREEN, TRACK, HOT, COLD, BAR_TOP, BAR_BOTTOM, BAR_EDGE, BTN_TOP, BTN_BOTTOM, BTN_EDGE, CARD_TOP, CARD_BOTTOM, CARD_EDGE, PRESS;
    static boolean dark;

    static boolean imperial;
    private static int choice = AUTO;

    /** An app update clears the app's own settings, so the feed keeps a copy with the history. */
    static void load(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("look", Context.MODE_PRIVATE);
        String units = "", theme = "";
        try {
            java.util.List<String> l = Feed.lines(new java.io.File(Feed.DIR, "look.txt"));
            String[] k = l.isEmpty() ? new String[0] : l.get(0).split(" ");
            if (k.length == 2) { units = k[0]; theme = k[1]; }
        } catch (java.io.IOException e) { /* never saved */ }
        imperial = p.getBoolean("imperial", units.equals("imperial"));
        choice = p.getInt("choice", theme.equals("1") ? LIGHT : theme.equals("2") ? DARK : AUTO);
    }

    static int choice() { return choice; }

    /** Saves both settings; returns the command that has the feed keep its copy. */
    static String choose(Context c, boolean us, int theme) {
        imperial = us;
        choice = theme;
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putBoolean("imperial", us).putInt("choice", theme).commit();
        return "look " + (us ? "imperial " : "metric ") + theme;
    }

    static String units(String s) { return imperial ? Units.imperial(s) : s; }

    static boolean wantsDark(Context c, Configuration f) {
        int n = choice;
        return n == AUTO ? (f.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES || evening(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) : n == DARK;
    }

    static boolean evening(int hour) { return hour >= 18 || hour < 7; }

    static void use(boolean night) {
        dark = night;
        BG = night ? 0xff12181a : 0xfff3f5f6;
        EDGE = night ? 0xff253034 : 0xffd0d8db;
        TEXT = night ? 0xffffffff : 0xff172022;
        DIM = night ? 0xff8d9a9f : 0xff56656a;
        ACCENT = night ? 0xff85deed : 0xff317f8f;
        RED = night ? 0xffff6b5f : 0xffc93a2f;          // a little lighter than the NEMESIS red, to read as text on dark
        AMBER = night ? 0xffe9a23b : 0xff9a6200;
        GREEN = night ? 0xff72d98b : 0xff1d7f45;
        TRACK = night ? 0xff2a3438 : 0xffd0d9dc;
        HOT = night ? 0xff6b2f2b : 0xffe9b4ae;
        COLD = night ? 0xff7db4ff : 0xff2b62b5;
        BAR_TOP = night ? 0xff1d2326 : 0xffffffff;
        BAR_BOTTOM = night ? 0xff14191b : 0xffe6ebed;
        BAR_EDGE = night ? 0xff000000 : 0xffc3ccd0;
        BTN_TOP = night ? 0xff2e3538 : 0xffffffff;
        BTN_BOTTOM = night ? 0xff1d2225 : 0xffe4e9eb;
        BTN_EDGE = night ? 0xff080b0c : 0xffb3c0c5;
        CARD_TOP = night ? 0xff1f272b : 0xffffffff;
        CARD_BOTTOM = night ? 0xff182023 : 0xffeaeef0;
        CARD_EDGE = night ? 0xff2b363a : 0xffb9c5c9;
        PRESS = night ? 0x24ffffff : 0x1a000000;
    }

    private static GradientDrawable shade(int top, int bottom, int edge, float round) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, bottom});
        g.setCornerRadius(round);
        if (edge != 0) g.setStroke(1, edge);
        return g;
    }

    static Drawable card(float dp) { return shade(CARD_TOP, CARD_BOTTOM, CARD_EDGE, 8 * dp); }

    static Drawable button(float dp) {
        int gap = Math.round(3 * dp);
        GradientDrawable over = new GradientDrawable();
        over.setColor(PRESS);
        over.setCornerRadius(6 * dp);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_pressed}, new InsetDrawable(new LayerDrawable(new Drawable[] {shade(BTN_BOTTOM, BTN_BOTTOM, BTN_EDGE, 6 * dp), over}), gap));
        s.addState(new int[0], new InsetDrawable(shade(BTN_TOP, BTN_BOTTOM, BTN_EDGE, 6 * dp), gap));
        return s;
    }

    static Drawable bar() { return shade(BAR_TOP, BAR_BOTTOM, 0, 0); }

    /** A flat tab: a line under the open one, and a patch while a finger is on it. */
    static Drawable tab(boolean open, float dp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_pressed}, new ColorDrawable(PRESS));
        s.addState(new int[0], open ? new InsetDrawable(new ColorDrawable(ACCENT), Math.round(10 * dp), Math.round(50 * dp), Math.round(10 * dp), 0) : new ColorDrawable(0));
        return s;
    }
}
