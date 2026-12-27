package com.g70.obd;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A recording of one drive, made by itself or asked for on the Help page: one line a second while the engine runs, plus
 * what happened when.
 * It only makes the text; the feed writes it to storage every few seconds, because switching the car off cuts the power.
 * No Android, so it can be tested on a PC.
 */
final class Recorder {
    static final String[] KINDS = {"Shaking or misfire", "Warning light", "Overheating", "Loss of power", "Strange noise", "Something else", "None: this drive was recorded automatically"};
    static final int AUTO = 6;
    private static final int KEEP_HELP = 5;
    private static final long WEEK = 7 * 86400000L, MOST = 30 << 20;
    private static final long CLOCK = 1767225600000L;       // 2026: an earlier time means the clock was not set yet

    static long time(String name) { return Long.parseLong(name.substring(name.indexOf('-') + 1)); }

    /**
     * What to delete: automatic ones older than a week, the ones the owner started beyond the newest five, and the oldest
     * automatic ones when all together take too much room. all is newest first.
     */
    static List<String> old(List<String> all, List<Long> sizes, long now) {
        List<String> l = new ArrayList<>();
        int asked = 0;
        long sum = 0;
        for (int i = 0; i < all.size(); i++) {
            String s = all.get(i);
            sum += sizes.get(i);
            if (s.startsWith("help-") ? ++asked > KEEP_HELP : time(s) > CLOCK && now - time(s) > WEEK || sum > MOST) { l.add(s); sum -= sizes.get(i); }
        }
        return l;
    }

    static final String HEAD = "G70REC1";
    static final int MAX_MS = 90 * 60000, IDLE_MS = 15 * 60000;
    /** Order of the numbers in an "r" line. */
    static final String[] COLUMNS = {"seconds", "rpm", "km/h", "pedal %", "brake", "coolant C", "oil C", "12V battery %", "boost psi", "torque Nm", "wheel hp",
            "trim1 %", "trim2 %", "long trim1 %", "long trim2 %", "lambda1", "lambda2", "lambda wanted", "timing deg", "volts", "intake C", "catalyst C",
            "misfires1", "misfires2", "misfires3", "misfires4", "misfires5", "misfires6"};
    static final int RPM = 1, KMH = 2, PEDAL = 3, COOLANT = 5, OIL = 6, BATTERY = 7, BOOST = 8, HP = 10, TRIM1 = 11, LONG1 = 13, LAMBDA1 = 15, WANTED = 17, CATALYST = 21, MISFIRE = 22;

    private final StringBuilder pending = new StringBuilder();
    private final long start;
    private long lastRow = -1, ranAt;
    private double rpm = Double.NaN, kmh = Double.NaN, pedal = Double.NaN, boost = Double.NaN, hp = Double.NaN;
    private int marks;

    Recorder(int kind, long wall, long now) {
        start = ranAt = now;
        pending.append(HEAD).append(',').append(wall).append(',').append(kind).append('\n');
    }

    private static double max(double a, double b) { return Double.isNaN(a) ? b : Double.isNaN(b) ? a : Math.max(a, b); }
    private String at(long now) { return String.format(Locale.US, "%.0f", (now - start) / 1000.0); }

    synchronized int mark(long now) { pending.append("m,").append(at(now)).append('\n'); return ++marks; }
    synchronized void alert(String text, long now) { pending.append("a,").append(at(now)).append(',').append(text.replace('\n', ' ')).append('\n'); }
    synchronized void end(String why, long now) { pending.append("e,").append(at(now)).append(',').append(why).append('\n'); }

    /** What has not been written yet. */
    synchronized String take() { String s = pending.toString(); pending.setLength(0); return s; }

    /** Why it should stop by itself, or null. */
    synchronized String over(long now) {
        return now - start > MAX_MS ? "stopped by itself after 90 minutes" : now - ranAt > IDLE_MS ? "stopped by itself because the engine was off" : null;
    }

    /** RPM, speed, pedal, boost and power keep the highest value of each second, so short peaks are not lost. */
    synchronized void step(Live l, long now) {
        if (!l.running) return;
        ranAt = now;
        rpm = max(rpm, l.rpm); kmh = max(kmh, l.speed); pedal = max(pedal, l.pedal); boost = max(boost, max(l.boost, l.topBoost)); hp = max(hp, l.power());
        if (lastRow >= 0 && now - lastRow < 1000) return;
        lastRow = now;
        double[] v = {rpm, kmh, pedal, l.brake, l.coolant, l.oil, l.battery < 0 ? Double.NaN : l.battery, boost, l.torque, hp, l.trim1, l.trim2, l.long1, l.long2,
                l.lambda1, l.lambda2, l.wanted, l.timing, l.volts, l.intake, l.catalyst};
        pending.append("r,").append(at(now));
        for (int i = 0; i < v.length; i++) pending.append(',').append(Double.isNaN(v[i]) || Double.isInfinite(v[i]) ? "" : String.format(Locale.US, i >= 14 && i <= 16 || i == 18 ? "%.2f" : i == 7 || i >= 10 && i <= 13 ? "%.1f" : "%.0f", v[i]));
        for (int m : l.misfires) pending.append(',').append(m < 0 ? "" : "" + m);
        pending.append('\n');
        rpm = kmh = pedal = boost = hp = Double.NaN;
    }
}
