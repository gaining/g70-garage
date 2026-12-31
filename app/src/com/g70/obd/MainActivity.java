package com.g70.obd;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The screens. Readings come from the feed service, everything else from the files the two services write. */
public class MainActivity extends Activity {
    private static final File DIR = new File("/data/nemesis/g70-obd");
    private static final int GAUGES = 0, POWER = 1, CAR = 2, CODES = 3, CARE = 4, TRIPS = 5, HELP = 6, SETTINGS = 7, MAX_HISTORY = 60;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Dtc dtc;
    private LinearLayout page;
    private ScrollView scroll;
    private final Button[] tabs = new Button[7];
    private int tab = GAUGES;
    private boolean example;
    private Scan picked;                // an earlier check opened from the history
    private List<Scan> scans = new ArrayList<>();
    private String problem;
    private long stamp = -1;
    private Link link;
    private LinearLayout gauges, power;
    private Button settings;
    private Dial rpm, oil, coolant, speed, boost, hp, torque;
    private Trace boostTrace, hpTrace;
    private LinearLayout weight;
    private long boostAt;
    private String shownAdapter = "";
    private TextView note, powerNote, powerMore;
    private long rebuilt;
    private String shownStatus = "";

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(Look.units(s));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setMinHeight(dp(50));
        b.setTextColor(Look.TEXT);
        b.setBackground(Look.button(getResources().getDisplayMetrics().density));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setOnClickListener(l);
        return b;
    }

    private void add(View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(4);
        page.addView(v, p);
    }

    private void line(String s, float sp, int color) { add(text(s, sp, color)); }

    private LinearLayout panel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Look.card(getResources().getDisplayMetrics().density));
        c.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(8);
        page.addView(c, p);
        return c;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Look.load(this);
        Look.use(Look.wantsDark(this, getResources().getConfiguration()));
        if (state != null) tab = state.getInt("tab", GAUGES);
        try {
            dtc = new Dtc(getAssets().open("codes.txt"));
        } catch (IOException e) {
            throw new IllegalStateException("codes.txt is missing from the app", e);
        }
        boolean wide = getResources().getDisplayMetrics().widthPixels >= dp(900);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Look.BG);
        // The bar goes from edge to edge. The rest stays just clear of the split-screen tab on the car's right edge.
        int side = dp(wide ? 26 : 12);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(side, 0, side, 0);
        LinearLayout bar = new LinearLayout(this);
        String[] names = {"Gauges", "Power", "Car", "DTC codes", "Maintenance", "Drives", "Help"};
        for (int i = 0; i < tabs.length; i++) {
            final int n = i;
            tabs[i] = button(names[i], new View.OnClickListener() { @Override public void onClick(View v) { open(n, null, false); } });
            tabs[i].setSingleLine(true);
            bar.addView(tabs[i], new LinearLayout.LayoutParams(0, dp(54), 1));
        }
        LinearLayout top = new LinearLayout(this);
        top.setBackground(Look.bar());
        top.setPadding(dp(8), 0, dp(8), 0);
        top.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        settings = button("Settings", new View.OnClickListener() { @Override public void onClick(View v) { open(SETTINGS, null, false); } });
        settings.setPadding(0, 0, 0, 0);
        top.addView(settings, new LinearLayout.LayoutParams(dp(112), dp(54)));
        root.addView(top);
        View edge = new View(this);
        edge.setBackgroundColor(Look.BAR_EDGE);
        root.addView(edge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(4), 0, dp(4), dp(16));
        scroll.addView(page);
        body.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        gauges = gauges();
        body.addView(gauges, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        power = power();
        body.addView(power, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        show();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("tab", tab); }

    /** The head unit went from day to night or back. */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration f) {
        super.onConfigurationChanged(f);
        if (Look.wantsDark(this, f) != Look.dark) recreate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Look.wantsDark(this, getResources().getConfiguration()) != Look.dark) { ui.post(new Runnable() { @Override public void run() { recreate(); } }); }
        stamp = -1;
        link = new Link();
        link.start();
        ui.post(refresh);
        ui.post(live);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresh);
        ui.removeCallbacks(live);
        link.end();
        endSearch();
        endShare();
    }

    @Override
    public void onBackPressed() {
        if (share != null || sending != null) { endShare(); redraw(); }
        else if (example || picked != null) open(CODES, null, false);
        else super.onBackPressed();
    }

    /** Looks for new lines every two seconds: a check takes about 15 seconds after the engine starts. */
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (sending == null && Look.wantsDark(MainActivity.this, getResources().getConfiguration()) != Look.dark) { recreate(); return; }     // it became evening or morning
            File f = new File(DIR, "scan.log");
            long now = f.lastModified() * 31 + f.length();
            if (now != stamp) {
                stamp = now;
                load();
                if (!example && picked == null && tab == CODES) redraw();
            }
            ui.postDelayed(this, 2000);
        }
    };

    private void load() {
        List<String> lines = new ArrayList<>();
        problem = null;
        for (String n : new String[] {"scan.log.1", "scan.log"}) {
            File f = new File(DIR, n);
            if (!f.exists()) {
                if (n.equals("scan.log")) problem = "The listener has not started yet. Restart the head unit, or reinstall this package with NEMESIS.";
                continue;
            }
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                try { for (String l; (l = r.readLine()) != null; ) lines.add(l); } finally { r.close(); }
            } catch (IOException e) {
                problem = "Could not read the saved checks: " + e.getMessage();
            }
        }
        scans = Scan.parse(lines);
    }

    private void open(int t, Scan s, boolean ex) {
        endShare();
        helpSays = null;
        sure = false;
        tab = t;
        picked = s;
        example = ex;
        show();
        scroll.scrollTo(0, 0);
    }

    private void show() {
        for (int i = 0; i < tabs.length; i++) { tabs[i].setTextColor(i == tab ? Look.ACCENT : Look.DIM); tabs[i].setBackground(Look.tab(i == tab, getResources().getDisplayMetrics().density)); tabs[i].setPadding(0, 0, 0, 0); }     // a background brings its own padding
        settings.setTextColor(tab == SETTINGS ? Look.ACCENT : Look.TEXT);
        page.removeAllViews();
        gauges.setVisibility(tab == GAUGES ? View.VISIBLE : View.GONE);
        power.setVisibility(tab == POWER ? View.VISIBLE : View.GONE);
        scroll.setVisibility(tab == GAUGES || tab == POWER ? View.GONE : View.VISIBLE);
        if (tab == GAUGES || tab == POWER) return;
        if (tab == CAR) { car(); return; }
        if (tab == CARE) { care(); return; }
        if (tab == TRIPS) { trips(); return; }
        if (tab == HELP) { help(); return; }
        if (tab == SETTINGS) { settings(); return; }
        if (example) {
            line("EXAMPLE: made-up codes, not your car", 18, Look.AMBER);
            check(Scan.example().get(0), false);
        } else if (picked != null) {
            check(picked, true);
        } else if (problem != null) {
            line(problem, 18, Look.AMBER);
        } else if (scans.isEmpty()) {
            line("No check recorded yet", 22, Look.TEXT);
            line("The car checks itself when you start the engine. Leave the head unit on for a minute after starting, then look here.", 17, Look.DIM);
            exampleButton();
        } else {
            check(scans.get(0), true);
            history();
            exampleButton();
        }
    }

    private Dial heat(String name, double max, double cold, double hot) {
        return Look.imperial ? new Dial(this, name, "°F", 32, Units.fahrenheit(max), Units.fahrenheit(cold), Units.fahrenheit(hot)) : new Dial(this, name, "°C", 0, max, cold, hot);
    }

    private static double degrees(double c) { return Look.imperial ? Units.fahrenheit(c) : c; }

    private void settings() {
        choices("Units", new String[] {"Metric", "Imperial"}, Look.imperial ? 1 : 0, true);
        choices("Theme", new String[] {"Automatic", "Light", "Dark"}, Look.choice(), false);
    }

    private void choices(String name, String[] all, int now, final boolean units) {
        LinearLayout p = panel(), r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(text(name, 20, Look.TEXT), new LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < all.length; i++) {
            final int n = i;
            Button b = button((i == now ? "✓  " : "") + all[i], new View.OnClickListener() { @Override public void onClick(View v) {
                Link.send(Look.choose(MainActivity.this, units ? n == 1 : Look.imperial, units ? Look.choice() : n), ui, new Link.Answer() { @Override public void got(String a) { } });
                recreate();
            } });
            if (i == now) b.setTextColor(Look.ACCENT);
            r.addView(b, new LinearLayout.LayoutParams(dp(180), dp(58)));
        }
        p.addView(r);
    }

    private LinearLayout gauges() {
        LinearLayout g = new LinearLayout(this), row = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        boolean us = Look.imperial;
        oil = heat("OIL", 160, Rules.OIL_COLD, Rules.OIL_WARN);
        rpm = new Dial(this, "ENGINE", "RPM", 0, 7000, 0, 6500);
        speed = us ? new Dial(this, "SPEED", "mph", 0, 180, 0, 181) : new Dial(this, "SPEED", "km/h", 0, 280, 0, 281);
        coolant = heat("COOLANT", 140, 70, Rules.COOLANT_WARN);
        Dial[] d = {oil, rpm, speed, coolant};
        float[] w = {1, 1.35f, 1.35f, 1};
        for (int i = 0; i < 4; i++) row.addView(d[i], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w[i]));
        g.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        note = text("", 18, Look.DIM);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(4), 0, dp(10));
        g.addView(note);
        return g;
    }

    private static boolean chosen() { return new File(DIR, Elm.FILE).exists(); }

    private String searching;               // what to say about a search, null before the first one
    private android.content.BroadcastReceiver found;

    private final java.util.Map<String, String> nearby = new java.util.LinkedHashMap<>();     // address, name
    private static boolean searchedItself;

    /** Listens for about 12 seconds. One device that calls itself an adapter is used at once; otherwise the list is shown. */
    private void search() {
        final android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
        if (found != null) return;
        nearby.clear();
        if (a == null || !a.isEnabled()) { searching = "Bluetooth is off."; return; }
        found = new android.content.BroadcastReceiver() { @Override public void onReceive(android.content.Context c, android.content.Intent i) {
            if (found == null) return;
            android.bluetooth.BluetoothDevice d = i.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE);
            if (d == null) { searched(); return; }
            String n = i.getStringExtra(android.bluetooth.BluetoothDevice.EXTRA_NAME);
            if (n == null || n.trim().isEmpty()) return;
            if (d.getBondState() == android.bluetooth.BluetoothDevice.BOND_BONDED) {
                if (Elm.looksRight(n)) blocked = n + " is paired with the head unit, which then keeps cutting it off. Remove it in the Bluetooth settings, then search again.";
            } else if (d.getType() == android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE) {
                if (Elm.looksRight(n)) blocked = n + " only speaks Bluetooth LE (4.0). This app needs a classic Bluetooth adapter.";
            } else nearby.put(d.getAddress(), n);
        } };
        android.content.IntentFilter f = new android.content.IntentFilter(android.bluetooth.BluetoothDevice.ACTION_FOUND);
        f.addAction(android.bluetooth.BluetoothDevice.ACTION_NAME_CHANGED);     // the name often comes later
        f.addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        registerReceiver(found, f);
        blocked = null;
        searching = "Searching...";
        if (!a.startDiscovery()) { endSearch(); searching = "The head unit would not search. Try again in a moment."; }
    }

    private String blocked;

    private void searched() {
        endSearch();
        String only = null;
        int n = 0;
        for (java.util.Map.Entry<String, String> e : nearby.entrySet()) if (Elm.looksRight(e.getValue())) { only = e.getKey(); n++; }
        if (n == 1) { searching = null; nearby.clear(); send("adapter use " + only); return; }
        android.content.SharedPreferences p = getSharedPreferences("search", MODE_PRIVATE);
        p.edit().putInt("empty", p.getInt("empty", 0) + 1).apply();
        searching = blocked != null ? blocked : n > 1 ? "More than one adapter nearby. Choose yours:"
                : nearby.isEmpty() ? "No adapter found. Check that it is plugged in and that no phone is using it." : "None of these calls itself an adapter. If yours is here, choose it:";
    }

    /** Once per start of the head unit, and not for ever: a search can make Bluetooth music stutter. */
    private void searchItself(Live l) {
        if (searchedItself || l == null || !l.running || l.sim) return;
        searchedItself = true;
        if (chosen() || adapterOff() || getSharedPreferences("search", MODE_PRIVATE).getInt("empty", 0) >= 3) return;
        if (((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).getMode() == android.media.AudioManager.MODE_NORMAL) search();
    }

    private void endSearch() {
        if (found == null) return;
        unregisterReceiver(found);
        found = null;
        if ("Searching...".equals(searching)) searching = null;
        android.bluetooth.BluetoothAdapter.getDefaultAdapter().cancelDiscovery();
    }

    private String adapterText(Live l) {
        if (!chosen()) return searching != null ? searching : "None. With an ELM327 type Bluetooth adapter this app also shows boost, fuel trims and misfires. Do not pair it with the head unit.";
        if (adapterOff()) return "Turned off here, so another app can use it.";
        int s = l == null ? Elm.WAITING : l.adapter;
        return s == Elm.LIVE ? "Connected. See Power." : s == Elm.CONNECTING ? "Connecting..." : s == Elm.OTHER_CAR ? "That adapter is in another car. Choose yours."
                : s == Elm.FAILED ? "Could not connect. Check that it is plugged in and that no phone is using it. Adapters that must be paired first do not work." : "Connects about 40 seconds after the engine starts.";
    }

    private void adapterSection() {
        shownAdapter = adapterText(link == null ? null : link.latest);
        line("OBD adapter (optional)", 20, Look.TEXT);
        line(shownAdapter, 17, Look.DIM);
        LinearLayout r = new LinearLayout(this);
        View.OnClickListener find = new View.OnClickListener() { @Override public void onClick(View v) { search(); redraw(); } };
        if (!chosen()) {
            if (found == null) {
                r.addView(button("Find adapter", find));
                for (java.util.Map.Entry<String, String> e : nearby.entrySet()) if (r.getChildCount() < 6) r.addView(button(e.getValue().length() > 18 ? e.getValue().substring(0, 18) : e.getValue(), sends("adapter use " + e.getKey())));
            }
        } else {
            r.addView(button(adapterOff() ? "Adapter: off" : "Adapter: on", sends(adapterOff() ? "adapter on" : "adapter off")));
            r.addView(button("Choose another", new View.OnClickListener() { @Override public void onClick(View v) { searching = null; nearby.clear(); send("adapter forget"); } }));
        }
        add(r);
    }

    private void redraw() { int y = scroll.getScrollY(); show(); scroll.scrollTo(0, y); }

    private static boolean adapterOff() { return new File(DIR, "no-adapter").exists(); }

    private LinearLayout power() {
        LinearLayout g = new LinearLayout(this), row = new LinearLayout(this), foot = new LinearLayout(this), words = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        boost = new Dial(this, "BOOST", "psi", -15, 25, 0, 26).decimals();
        hp = new Dial(this, "WHEEL HP", "estimated", 0, 450, 0, 451).also("Crank %.0f", Obd.crankHp(1));
        torque = Look.imperial ? new Dial(this, "TORQUE", "lb-ft, estimated", 0, 520, 0, 521) : new Dial(this, "TORQUE", "Nm, estimated", 0, 700, 0, 701);
        boostTrace = new Trace(this, "Boost, last 30 seconds (psi)", -15, 25, 10);
        hpTrace = new Trace(this, "Wheel hp, last 30 seconds", 0, 450, 100);
        row.addView(boost, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        row.addView(hp, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        row.addView(torque, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        row.addView(boostTrace, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f));
        row.addView(hpTrace, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f));
        g.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        words.setOrientation(LinearLayout.VERTICAL);
        powerNote = text("", 18, Look.DIM);
        powerMore = text("", 16, Look.DIM);
        words.addView(powerNote);
        words.addView(powerMore);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(dp(8), dp(4), 0, dp(8));
        foot.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        weight = new LinearLayout(this);
        weight.addView(button(Look.imperial ? "-110 lb" : "-50 kg", sends("weight -50")));
        weight.addView(button(Look.imperial ? "+110 lb" : "+50 kg", sends("weight 50")));
        foot.addView(weight);
        g.addView(foot);
        extras(false);
        return g;
    }

    /** What only an adapter can show stays out of sight without one. */
    private void extras(boolean on) {
        boost.setVisibility(on ? View.VISIBLE : View.GONE);
        boostTrace.setVisibility(on ? View.VISIBLE : View.GONE);
        hpTrace.setVisibility(on ? View.GONE : View.VISIBLE);
        weight.setVisibility(on ? View.GONE : View.VISIBLE);
    }

    private static String misfires(Live l) {
        String s = "";
        int known = 0;
        for (int i = 0; i < 6; i++) { if (l.misfires[i] >= 0) known++; if (l.misfires[i] > 0) s += (s.isEmpty() ? "" : ", ") + "cylinder " + (i + 1) + ": " + l.misfires[i]; }
        return !s.isEmpty() ? s : known > 0 ? "none" : "still counting";
    }

    private void livePower(Live l) {
        Live x = l == null ? new Live() : l;
        long now = android.os.SystemClock.elapsedRealtime();
        if (!Double.isNaN(x.boost)) boostAt = now;
        boolean on = boostAt > 0 && now - boostAt < 15000;          // a short dropout does not rearrange the screen
        if (on != (boost.getVisibility() == View.VISIBLE)) extras(on);
        boost.set(x.boost, x.maxBoost);
        hp.set(x.power(), x.maxPower());
        double t = Look.imperial ? Units.LBFT : 1;
        torque.set(Double.isNaN(x.nm()) ? x.nm() : Math.max(0, x.nm()) * t, x.maxNm() * t);
        boostTrace.add(x.boost);
        hpTrace.add(x.power());
        String sim = x.sim ? "SIMULATED, not your car     " : "";
        boolean bad = false;
        for (int m : x.misfires) bad |= m >= Rules.MISFIRES;
        if (l == null) powerNote.setText("Waiting for the car's readings...");
        else if (on) powerNote.setText(sim + "Misfires this drive: " + misfires(l));
        else powerNote.setText(sim + Look.units("Worked out from how fast the car gains speed, at " + String.format(Locale.US, "%,d", x.weight) + " kg with people and fuel."));
        powerNote.setTextColor(bad ? Look.RED : l == null || x.sim ? Look.AMBER : Look.TEXT);
        powerMore.setText(Look.units(on ? "Fuel trim " + num(x.trim1, "%+.0f%%") + " / " + num(x.trim2, "%+.0f%%") + "     Intake air " + num(x.intake, "%.0f °C") + "     Catalyst " + num(x.catalyst, "%.0f °C") + "     Fuel " + num(x.fuel, "%.0f%%")
                : "An estimate for a flat road without wind: uphill reads low, downhill reads high."));
    }

    private static String crank(String wheel) {
        try { return String.format(Locale.US, " / %.0f crank hp", Obd.crankHp(Double.parseDouble(wheel))); } catch (NumberFormatException e) { return ""; }
    }

    private static String num(double v, String f) { return Double.isNaN(v) ? "--" : String.format(Locale.US, f, v); }

    private final Gear gear = new Gear();

    /** Ten times a second while the app is on screen. */
    private final Runnable live = new Runnable() {
        @Override public void run() {
            Live l = link.latest;
            searchItself(l);
            int g = l == null || !l.running ? gear.step(0, 0, android.os.SystemClock.elapsedRealtime()) : gear.step(l.rpm, l.speed, android.os.SystemClock.elapsedRealtime());
            if (tab == GAUGES) {
                Live x = l == null ? new Live() : l;
                rpm.set(x.rpm, x.maxRpm); oil.set(degrees(x.oil), degrees(x.maxOil)); coolant.set(degrees(x.coolant), degrees(x.maxCoolant));
                double k = Look.imperial ? Units.MILE : 1, quick = Look.imperial ? x.best60 : x.best;
                speed.set(x.speed * k, x.maxSpeed * k);
                note.setTextColor(l == null || l.sim ? Look.AMBER : Look.DIM);
                note.setText(l == null ? "Waiting for the car's readings..." : (l.sim ? "SIMULATED, not your car     " : l.running ? "" : "Engine off     ")
                        + "Gear (estimated) " + (g == 0 ? "--" : "" + g) + "     Pedal " + num(l.pedal, "%.0f") + "%     Brake " + num(l.brake, "%.0f") + (Look.imperial ? "     0-60 mph" : "     0-100 km/h") + " this drive: " + num(quick, "%.1f s"));
            } else if (tab == POWER) livePower(l);
            else if (tab == HELP) liveHelp(l);
            else if (tab == CAR && android.os.SystemClock.elapsedRealtime() - rebuilt > 2000 && (!statusText(l).equals(shownStatus) || !adapterText(l).equals(shownAdapter))) { int y = scroll.getScrollY(); show(); scroll.scrollTo(0, y); }
            ui.postDelayed(this, 100);
        }
    };

    private static String flag(int v, String ok, String bad) { return v == 0 ? ok : Live.flagged(v) ? bad : "No information"; }

    private static String statusText(Live l) {
        if (l == null) return "";
        String[] n = {"front left", "front right", "rear left", "rear right"};
        String t = "";
        boolean unknown = false;
        for (int i = 0; i < 4; i++) { if (Live.flagged(l.tires[i])) t += (t.isEmpty() ? "" : ", ") + n[i]; else if (l.tires[i] != 0) unknown = true; }
        return "12V battery|" + (l.battery < 0 ? "No information" : l.battery + "%") + (l.battery >= 0 && l.battery < Rules.BATTERY_LOW ? "  LOW" : "")
                + "\nTire pressure|" + (!t.isEmpty() ? "CHECK " + t : unknown ? "No information" : "OK")
                + "\nBrake fluid|" + flag(l.brakeFluid, "OK", "LOW") + "\nWasher fluid|" + flag(l.washer, "OK", "LOW")
                + "\nFuel|" + flag(l.fuelLow, "OK", "LOW") + (l.range < 0 ? "" : ",  about " + l.range + " km left")
                + (Double.isNaN(l.outside) ? "" : "\nOutside|" + num(l.outside, "%.0f °C"))
                + "\nEngine oil temperature|" + num(l.oil, "%.0f °C") + "\nCoolant temperature|" + num(l.coolant, "%.0f °C")
                + "\nOdometer|" + num(l.odo, "%.0f km") + "\nWindows|" + windows(l) + engine(l);
    }

    /** Rows that only an adapter can fill. Long term trims, because the short term ones never sit still. */
    private static String engine(Live l) {
        if (Double.isNaN(l.boost)) return "";
        boolean bad = false;
        for (int m : l.misfires) bad |= m >= Rules.MISFIRES;
        return "\nFuel tank|" + num(l.fuel, "%.0f%%") + "\nMisfires this drive|" + (bad ? "CHECK " : "") + misfires(l)
                + "\nLong term fuel trim|bank 1 " + num(l.long1, "%+.1f%%") + ",  bank 2 " + num(l.long2, "%+.1f%%")
                + "\nCatalytic converter|" + num(Double.isNaN(l.catalyst) ? l.catalyst : Math.round(l.catalyst / 10) * 10.0, "%.0f °C");
    }

    private static String windows(Live l) {
        String[] n = {"driver", "passenger", "rear left", "rear right"};
        String s = "";
        for (int i = 0; i < 4; i++) { if (l.windows[i] < 0 || l.windows[i] > 200) return "No information"; if (l.windows[i] != 0) s += (s.isEmpty() ? "" : ", ") + n[i]; }
        return s.isEmpty() ? "Closed" : "Open: " + s;
    }

    /** What can honestly be said about the electrics: the units' own code checks, and this head unit. */
    private void electrical() {
        line("Electrical", 20, Look.TEXT);
        LinearLayout p = panel();
        int[] id = {0xB0, 0xA8, 0xA1, 0xA5, 0x9F};
        String[] n = {"Body electronics", "Brakes (ABS)", "Power steering", "Suspension", "Front radar"};
        Scan s = scans.isEmpty() ? null : scans.get(0);
        for (int i = 0; i < id.length; i++) {
            Scan.Unit u = s == null ? null : s.units.get(id[i]);
            int c = u == null ? 0 : u.codes.size();
            boolean ok = u != null && u.result == Scan.Result.NO_CODES;
            p.addView(row(n[i], c > 0 ? codes(c) + ", see Codes" : ok ? "No codes" : "Not checked", c > 0 ? Look.RED : ok ? Look.GREEN : Look.DIM));
        }
        android.os.StatFs f = new android.os.StatFs("/data");
        long free = f.getAvailableBytes() >> 20, up = android.os.SystemClock.elapsedRealtime() / 60000;
        p.addView(row("Head unit storage", free + " MB free", free < 100 ? Look.AMBER : Look.GREEN));
        android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
        p.addView(row("Head unit memory", (m.availMem >> 20) + " MB free", m.lowMemory ? Look.AMBER : Look.GREEN));
        p.addView(row("Head unit running for", up / 60 + " h " + up % 60 + " min", Look.TEXT));
        line("Cameras, mirrors and heating do not report their health to this app.", 15, Look.DIM);
    }

    private void car() {
        rebuilt = android.os.SystemClock.elapsedRealtime();
        shownStatus = statusText(link == null ? null : link.latest);
        if (shownStatus.isEmpty()) line("Waiting for the car's readings...", 18, Look.AMBER);
        else {
            if (link.latest != null && link.latest.sim) line("SIMULATED, not your car", 16, Look.AMBER);
            LinearLayout p = panel();
            for (String s : shownStatus.split("\n")) {
                String[] k = s.split("\\|");
                boolean bad = k[1].contains("LOW") || k[1].startsWith("CHECK");
                p.addView(row(k[0], k[1], bad ? Look.RED : k[1].startsWith("No info") ? Look.DIM : k[1].startsWith("OK") ? Look.GREEN : Look.TEXT));
            }
        }
        line("The car does not share oil or coolant levels. Check those by hand.", 15, Look.DIM);
        final boolean quiet = new File(DIR, "quiet").exists();
        add(button(quiet ? "Pop-up warnings: only urgent ones" : "Pop-up warnings: on", new View.OnClickListener() { @Override public void onClick(View v) { send(quiet ? "quiet off" : "quiet on"); } }));
        adapterSection();
        electrical();
        line("Recent warnings", 20, Look.TEXT);
        List<String> l = read("alerts.log");
        if (l.isEmpty()) line("None", 17, Look.DIM);
        LinearLayout p = l.isEmpty() ? null : panel();
        for (int i = l.size() - 1, n = 0; i >= 0 && n < 20; i--) {
            String[] k = l.get(i).split("\\|", 3);
            if (k.length < 3) continue;
            n++;
            p.addView(text(k[0] + "   " + k[2], 17, k[1].equals("2") ? Look.RED : k[1].equals("1") ? Look.AMBER : Look.TEXT));
        }
    }

    private LinearLayout row(String a, String b, int color) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(3), 0, dp(3));
        r.addView(text(a, 18, Look.DIM), new LinearLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(text(b, 18, color));
        return r;
    }

    private List<String> read(String name) {
        try { return Feed.lines(new File(DIR, name)); } catch (IOException e) { return new ArrayList<>(); }
    }

    private void send(String command) {
        Link.send(command, ui, new Link.Answer() { @Override public void got(String a) { redraw(); } });
    }

    private View.OnClickListener sends(final String c) { return new View.OnClickListener() { @Override public void onClick(View v) { send(c); } }; }

    private static String big(int km) { return String.format(Locale.US, "%,d km", km); }

    /** In miles to the nearest hundred, because the defaults are round numbers of km. */
    private static String every(int km) { return Look.imperial ? String.format(Locale.US, "%,d mi", Math.round(km * Units.MILE / 100) * 100) : big(km); }

    private void care() {
        Care c = new Care();
        c.read(read("care.txt"));
        Live l = link == null ? null : link.latest;
        List<String> used = read(Service.FILE);
        double odo = l == null ? Double.NaN : l.odo;
        int today = Feed.today(), step = Look.imperial ? 1609 : 1000;       // a thousand miles, or km
        line("Starts from Genesis's normal schedule for the 3.3T. For cold weather, road salt, short trips or hard driving, Genesis says to do things more often.", 16, Look.DIM);
        for (Care.Item i : c.items) {
            LinearLayout p = panel(), r = new LinearLayout(this);
            String s;
            int color = Look.TEXT;
            if (!i.set()) { s = "Not set. Press Done now, then adjust when it was last done."; color = Look.DIM; }
            else {
                int km = i.kmLeft(odo), d = i.daysLeft(today);
                s = i.due(odo, today) ? "DUE" : "";
                if (km != Integer.MAX_VALUE) s += (s.isEmpty() ? "" : "   ") + (km > 0 ? big(km) + " left" : big(-km) + " over");
                if (d != Integer.MAX_VALUE) s += (s.isEmpty() ? "" : "   ") + (d > 0 ? d + " days left" : -d + " days over");
                if (s.isEmpty()) s = "Waiting for the odometer";
                color = i.due(odo, today) ? Look.RED : km < 1000 || d < 15 ? Look.AMBER : Look.GREEN;
            }
            p.addView(text(i.name, 19, Look.TEXT));
            p.addView(text(s, 17, color));
            if (i.id.equals("oil") && !used.isEmpty() && c.isFromCar(used.get(0))) p.addView(text("Read from the car's own service record. It updates when the dealer or you reset it in the car.", 16, Look.DIM));
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(button("Done now", sends("done " + i.id)));
            if (i.everyKm > 0) {
                if (i.lastKm >= 0) {
                    r.addView(text("   Last at " + big(i.lastKm) + " ", 16, Look.DIM));
                    r.addView(button("-1,000", sends("last " + i.id + " -" + step)));
                    r.addView(button("+1,000", sends("last " + i.id + " " + step)));
                }
                r.addView(text("   Every " + every(i.everyKm) + " ", 16, Look.DIM));
                r.addView(button("-1,000", sends("every " + i.id + " -" + step)));
                r.addView(button("+1,000", sends("every " + i.id + " " + step)));
            }
            p.addView(r);
        }
    }

    /** The drive's best start. Drives from before 3.6.0 have no 0-60 time. */
    private static String quick(String[] k) {
        String s = !Look.imperial ? k[7] : k.length > 10 ? k[10] : "-";
        return s.equals("-") ? "" : "     " + (Look.imperial ? "0-60" : "0-100") + " in " + s + " s";
    }

    private void trips() {
        List<String> l = read("trips.log");
        if (l.isEmpty()) { line("No drives yet", 22, Look.TEXT); line("A drive is saved shortly after you turn the engine off, or at the next start.", 17, Look.DIM); return; }
        for (int i = l.size() - 1, n = 0; i >= 0 && n < 50; i--) {
            String[] k = l.get(i).split("\\|");
            if (k.length < 8) continue;
            n++;
            LinearLayout p = panel();
            p.addView(text(k[0] + "     " + k[1] + " min     " + k[2] + " km", 19, Look.TEXT));
            p.addView(text("Top " + k[3] + " km/h,  " + k[4] + " RPM     Hottest: coolant " + k[5] + " °C, oil " + k[6] + " °C" + quick(k)
                    + (k.length < 10 || k[8].equals("-") ? "" : "     Boost " + k[8] + " psi")
                    + (k.length < 10 || k[9].equals("-") ? "" : "     About " + k[9] + " wheel hp" + crank(k[9])), 16, Look.DIM));
        }
    }

    private static final String STOPPING = "Making the report...";
    private int kind = -1;                  // the problem chosen on the Help page
    private String helpSays, sending;       // an answer to show; the recording on the send screen
    private boolean sure, helpBusy;
    private Share share;
    private TextView recording;
    private long recordingSince;

    private void endShare() {
        if (share != null) share.close();
        share = null;
        sending = null;
    }

    private void helpSend(String c) {
        if (helpBusy) return;               // a second press while the first is on its way
        helpBusy = true;
        sure = false;
        helpSays = c.equals("stop") ? STOPPING : c.startsWith("usb") ? "Copying to the USB drive. Do not unplug it yet." : null;
        Link.send("help " + c, ui, new Link.Answer() { @Override public void got(String a) {
            helpBusy = false;
            helpSays = a == null ? "The app's service did not answer. Try again in a moment." : a.equals("ok") ? null : a;
            if (tab == HELP) redraw();
        } });
        redraw();
    }

    private View.OnClickListener helps(final String c) { return new View.OnClickListener() { @Override public void onClick(View v) { helpSend(c); } }; }

    private static String when(String name) { return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new java.util.Date(Recorder.time(name))); }

    /** Records what the car does while something is wrong, for the owner to show to an AI. */
    private void help() {
        recording = null;
        if (sending != null) { sendPage(); return; }
        if (helpSays != null) line(helpSays, 18, Look.AMBER);
        if (STOPPING.equals(helpSays)) return;
        List<String> now = read("help.now");
        String[] n = now.isEmpty() ? new String[0] : now.get(0).split("\\|");
        if (n.length == 3) { recordingPage(n); return; }
        line("Something wrong with the car?", 22, Look.TEXT);
        line("Record a normal drive, then let an AI help you work out what it could be. What is the problem?", 17, Look.DIM);
        LinearLayout r = new LinearLayout(this);
        for (int i = 0; i < Recorder.AUTO; i++) {
            final int k = i;
            Button b = button(Recorder.KINDS[i], new View.OnClickListener() { @Override public void onClick(View v) { kind = k; sure = false; redraw(); } });
            if (i == kind) b.setTextColor(Look.ACCENT);
            r.addView(b);
        }
        add(r);
        Button go = button("Start recording", helps("start " + kind));
        go.setEnabled(kind >= 0);
        go.setTextColor(kind >= 0 ? Look.GREEN : Look.DIM);
        add(go);
        line("Drive gently. Do not push the car to make it happen. If the check engine light keeps flashing or the engine overheats, stop as soon as it is safe.", 16, Look.AMBER);
        if (!chosen()) line("Without an OBD adapter the recording has no misfires, boost or fuel readings. See Car.", 15, Look.DIM);
        final boolean off = new File(DIR, "no-logs").exists();
        List<String> all = Feed.recordings(DIR);
        Button self = button(off ? "Log every drive: off" : "Log every drive: on", helps(off ? "auto on" : "auto off"));
        if (all.isEmpty()) {
            line("Logs", 20, Look.TEXT);
            add(self);
            line(off ? "Only what you record yourself is kept." : "Each drive is saved here when you switch the engine off, and kept for 7 days.", 17, Look.DIM);
            return;
        }
        Button clear = button(sure ? "Tap again to delete " + (all.size() == 1 ? "it" : "all " + all.size()) : "Clear logs", new View.OnClickListener() { @Override public void onClick(View v) {
            if (sure) helpSend("clear"); else { sure = true; redraw(); }
        } });
        if (sure) clear.setTextColor(Look.RED);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text("Logs", 20, Look.TEXT), new LinearLayout.LayoutParams(dp(234), ViewGroup.LayoutParams.WRAP_CONTENT));
        top.addView(button("Save all to USB", helps("usb all")));
        top.addView(clear);
        top.addView(self);
        add(top);
        long size = 0;
        LinearLayout p = panel();
        int shown = 0;
        for (final String s : all) {
            size += Feed.size(DIR, s);
            if (++shown > 40) continue;
            LinearLayout x = new LinearLayout(this);
            x.setGravity(Gravity.CENTER_VERTICAL);
            x.addView(text(when(s) + (s.startsWith("help-") ? "   recorded by you" : "   drive"), 18, Look.TEXT), new LinearLayout.LayoutParams(dp(380), ViewGroup.LayoutParams.WRAP_CONTENT));
            x.addView(button("Send to AI", new View.OnClickListener() { @Override public void onClick(View v) { sure = false; helpSays = null; sending = s; redraw(); scroll.scrollTo(0, 0); } }));
            x.addView(button("Save to USB", helps("usb " + s)));
            p.addView(x);
        }
        line("These use " + Math.max(1, size >> 10) + " KB. Drives are kept for 7 days, and the newest 5 that you record yourself stay longer. Older ones are deleted by themselves. Clearing does not touch the Drives page, trouble codes or maintenance.", 15, Look.DIM);
    }

    private void recordingPage(String[] n) {
        try { recordingSince = Long.parseLong(n[0]); } catch (NumberFormatException e) { recordingSince = System.currentTimeMillis(); }
        recording = text("", 24, Look.RED);
        add(recording);
        line("Drive normally. You can use other apps meanwhile. Come back here to stop.", 17, Look.DIM);
        LinearLayout r = new LinearLayout(this);
        Button m = button("It just happened" + (n[2].equals("0") ? "" : "  (" + n[2] + ")"), helps("mark"));
        m.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        r.addView(m, new LinearLayout.LayoutParams(dp(520), dp(130)));
        Button s = button("Stop", helps("stop"));
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        r.addView(s, new LinearLayout.LayoutParams(dp(240), dp(130)));
        add(r);
        line("Press \"It just happened\" when you feel the problem, only if it is safe, or ask a passenger.", 17, Look.DIM);
        line("If the check engine light keeps flashing or the engine overheats, stop as soon as it is safe.", 16, Look.AMBER);
        liveHelp(link == null ? null : link.latest);
    }

    private void liveHelp(Live l) {
        if (share != null && share.opened && phone != null) { phone.setText("Your phone has opened the page."); phone.setTextColor(Look.GREEN); }
        if (recording == null) return;
        long s = Math.max(0, (System.currentTimeMillis() - recordingSince) / 1000);
        recording.setText("Recording  " + Report.clock(s) + (l == null ? "" : !l.running ? "     waiting for the engine" : l.adapter == Elm.LIVE ? "     with adapter" : ""));
        if (s % 3 == 0 && s != checked) { checked = s; if (!new File(DIR, "help.now").exists() && !helpBusy) redraw(); }      // it stopped by itself
    }

    private long checked;
    private TextView phone;

    /** The head unit's own Wi-Fi address, or null. Never the mobile network or the car's internal one. */
    private static java.net.InetAddress wifi() {
        try {
            for (java.net.NetworkInterface i : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                if (!i.isUp() || !i.getName().matches(android.os.Build.HARDWARE.matches("goldfish|ranchu") ? "eth0" : "(wlan|ap|p2p|swlan).*")) continue;
                for (java.net.InetAddress a : java.util.Collections.list(i.getInetAddresses())) if (a instanceof java.net.Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) return a;
            }
        } catch (java.net.SocketException e) { /* no network */ }
        return null;
    }

    private static String all(File f) throws IOException {
        StringBuilder b = new StringBuilder();
        for (String s : Feed.lines(f)) b.append(s).append('\n');
        return b.toString();
    }

    private void sendPage() {
        line("Send to AI", 24, Look.TEXT);
        LinearLayout r = new LinearLayout(this), words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(20), 0, 0, 0);
        Button back = button("Back", new View.OnClickListener() { @Override public void onClick(View v) { endShare(); redraw(); } });
        java.net.InetAddress a = wifi();
        try {
            if (a == null) throw new IOException("The head unit is not on Wi-Fi.");
            if (share == null) share = new Share(a, all(new File(DIR, sending + ".txt")), all(new File(DIR, sending + ".csv")));
            r.addView(new QrView(this, share.url()), new LinearLayout.LayoutParams(dp(290), dp(290)));
            words.addView(text("1.  Put your phone on the same Wi-Fi as the car, or connect the car to your phone's hotspot.", 19, Look.TEXT));
            words.addView(text("2.  Point the phone's camera at the code and open the page.", 19, Look.TEXT));
            words.addView(text("3.  Tap Copy report, then paste it into any AI app.", 19, Look.TEXT));
            words.addView(text("Or type:  " + share.url(), 16, Look.DIM));
            phone = text("Waiting for your phone. The page works only while this screen is open.", 17, Look.DIM);
            words.addView(phone);
        } catch (IOException e) {
            words.addView(text(e.getMessage(), 20, Look.AMBER));
            words.addView(text("Turn on Wi-Fi and connect to your home network or your phone's hotspot, then come back. Or go back and use Save to USB.", 18, Look.TEXT));
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(12);
        words.addView(back, p);
        r.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        page.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void exampleButton() {
        add(button("Show an example with codes", new View.OnClickListener() { @Override public void onClick(View v) { open(CODES, null, true); } }));
    }

    private static String systems(int n) { return n == 1 ? "1 system" : n + " systems"; }

    private static String codes(int n) { return n == 1 ? "1 code" : n + " codes"; }

    private void check(Scan s, boolean time) {
        int codes = s.codeCount(), silent = s.units.size() - s.answered();
        if (codes > 0) line(codes(codes) + " found", 26, Look.RED);
        else if (s.answered() == 0) line("Nothing answered", 26, Look.AMBER);
        else line("No codes in the " + systems(s.answered()) + " that answered", 26, Look.GREEN);
        if (time) line("Checked " + s.time.substring(0, 16), 16, Look.DIM);
        for (Scan.Unit u : s.units.values()) for (Scan.Code c : u.codes) {
            LinearLayout p = panel();
            TextView t = text(c.code + "   " + u.name + "  -  " + c.state + (c.lamp ? ", warning light requested" : ""), 19, c.now || c.lamp ? Look.RED : Look.AMBER);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            p.addView(t);
            p.addView(text(dtc.meaning(c.code), 18, Look.TEXT));
            String h = Dtc.hint(c.code);
            if (h != null) p.addView(text(h, 16, Look.DIM));
        }
        LinearLayout known = panel();
        known.addView(text("Known recall: G70 3.3T, 2019 to 2022", 19, Look.TEXT));
        known.addView(text(Dtc.RECALL, 16, Look.DIM));
        LinearLayout p = panel();
        for (Scan.Unit u : s.units.values()) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(3), 0, dp(3));
            r.addView(text(u.name, 18, Look.TEXT), new LinearLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT));
            boolean ok = u.result == Scan.Result.NO_CODES;
            String w = ok ? "No codes" : u.result == Scan.Result.CODES ? codes(u.codes.size()) : u.result == Scan.Result.REFUSED ? "Would not say"
                    : u.result == Scan.Result.UNREADABLE ? "Answer could not be read" : "No answer";
            r.addView(text(w, 18, ok ? Look.GREEN : u.result == Scan.Result.CODES ? Look.RED : Look.DIM));
            p.addView(r);
        }
        if (silent > 0) line("No answer is not a fault by itself: the car may not have that unit, or it is part of another one. It also does not mean \"no codes\".", 15, Look.DIM);
        line((s.units.containsKey(0xA3) ? "" : "Airbags were not part of this check. ") + "Any warning light on the dash still counts, whatever this says.", 15, Look.DIM);
    }

    /** Every check before the latest one. */
    private void history() {
        if (scans.size() > 1) line("Earlier checks (tap one to open it)", 20, Look.TEXT);
        for (final Scan s : scans.subList(1, Math.min(scans.size(), MAX_HISTORY + 1))) {
            int c = s.codeCount();
            StringBuilder b = new StringBuilder(s.time.substring(0, 16) + "     ");
            if (c == 0) b.append(s.answered() == 0 ? "Nothing answered" : "No codes, " + systems(s.answered()) + " answered");
            else for (Scan.Unit u : s.units.values()) for (Scan.Code k : u.codes) if (b.length() < 90) b.append(k.code).append("  ");
            LinearLayout p = panel();
            p.addView(text(b.toString(), 18, c > 0 ? Look.RED : s.answered() == 0 ? Look.AMBER : Look.TEXT));
            p.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { open(CODES, s, false); } });
        }
    }
}
