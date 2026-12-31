package com.g70.obd;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/** Turns a recording into a text that any AI chat can read: what to do, a summary, what happened when, and a short table. */
final class Report {
    /** The phone page puts the owner's own words here. */
    static final String OWNER = "(The owner did not fill this in. Ask them.)";
    private static final int ROWS = 200, BEFORE = 12, AROUND = 15;

    private final List<double[]> rows = new ArrayList<>();
    private final List<Integer> marks = new ArrayList<>();
    private final List<String> alerts = new ArrayList<>();
    private long wall;
    private int kind = 5, length;
    private String ended = "the head unit was switched off or restarted";
    private final StringBuilder b = new StringBuilder();

    private Report() { }

    /** Null when the lines are not a recording. A last line cut short by a power loss is skipped. */
    static String make(List<String> lines, List<Scan> scans, Dtc dtc) {
        Report r = new Report();
        return r.read(lines) ? r.text(scans, dtc) : null;
    }

    /** Seconds with readings, to tell a drive from a moment of idling. */
    static int seconds(List<String> lines) { int n = 0; for (String l : lines) if (l.startsWith("r,")) n++; return n; }

    private boolean read(List<String> lines) {
        if (lines.isEmpty() || !lines.get(0).startsWith(Recorder.HEAD + ",")) return false;
        String[] h = lines.get(0).split(",");
        try { wall = Long.parseLong(h[1]); kind = Integer.parseInt(h[2]); } catch (RuntimeException e) { return false; }
        if (kind < 0 || kind >= Recorder.KINDS.length) kind = 5;
        for (String l : lines) try {
            String[] p = l.split(",", l.startsWith("r,") ? -1 : 3);
            if (p[0].equals("r") && p.length == Recorder.COLUMNS.length + 1) {
                double[] d = new double[p.length - 1];
                for (int i = 0; i < d.length; i++) d[i] = p[i + 1].isEmpty() ? Double.NaN : Double.parseDouble(p[i + 1]);
                rows.add(d);
                length = Math.max(length, (int) d[0]);
            } else if (p[0].equals("m")) { marks.add(Integer.parseInt(p[1])); length = Math.max(length, Integer.parseInt(p[1])); }
            else if (p[0].equals("a") && p.length == 3) alerts.add(clock(Integer.parseInt(p[1])) + "  " + p[2]);
            else if (p[0].equals("e") && p.length == 3) { length = Math.max(length, Integer.parseInt(p[1])); ended = p[2]; }
        } catch (NumberFormatException e) { /* damaged line */ }
        return true;
    }

    static String clock(double s) { return String.format(Locale.US, "%d:%02d", (int) s / 60, (int) s % 60); }
    private static String n(double v, int digits) { return Double.isNaN(v) ? "-" : String.format(Locale.US, "%." + digits + "f", v); }
    private void line(String s) { b.append(s).append('\n'); }

    /** Lowest, average and highest, or nothing when it was never measured. */
    private boolean range(String name, int c, int digits, String unit) {
        double lo = Double.NaN, hi = Double.NaN, sum = 0;
        int k = 0;
        for (double[] r : rows) if (!Double.isNaN(r[c])) { lo = k == 0 ? r[c] : Math.min(lo, r[c]); hi = k == 0 ? r[c] : Math.max(hi, r[c]); sum += r[c]; k++; }
        if (k > 0) line("- " + name + ": " + n(lo, digits) + " to " + n(hi, digits) + unit + ", average " + n(sum / k, digits));
        return k > 0;
    }

    private String state(double[] r) {
        String s = "RPM " + n(r[Recorder.RPM], 0) + ", " + n(r[Recorder.KMH], 0) + " km/h, pedal " + n(r[Recorder.PEDAL], 0) + "%";
        if (!Double.isNaN(r[Recorder.BOOST])) s += ", boost " + n(r[Recorder.BOOST], 1) + " psi";
        s += ", coolant " + n(r[Recorder.COOLANT], 0) + " C, oil " + n(r[Recorder.OIL], 0) + " C";
        if (!Double.isNaN(r[Recorder.LAMBDA1])) s += ", lambda " + n(r[Recorder.LAMBDA1], 2);
        return s;
    }

    /** The hardest working second from "before" seconds earlier up to row i. */
    private double[] hardest(int i, int before) {
        double[] best = rows.get(i);
        for (int k = i; k >= 0 && rows.get(i)[0] - rows.get(k)[0] <= before; k--) {
            double[] r = rows.get(k);
            int c = Double.isNaN(r[Recorder.BOOST]) || Double.isNaN(best[Recorder.BOOST]) ? Recorder.PEDAL : Recorder.BOOST;
            if (r[c] > best[c]) best = r;
        }
        return best;
    }

    private String text(List<Scan> scans, Dtc dtc) {
        boolean adapter = false;
        for (double[] r : rows) adapter |= !Double.isNaN(r[Recorder.BOOST]);
        line("HELP ME FIND OUT WHAT IS WRONG WITH MY CAR");
        line("");
        line("You are helping the owner of a Genesis G70. They are probably not a mechanic. Below is a recording made by the G70 Garage app on the car's own screen.");
        line("If it is the 3.3T: a twin-turbo V6 that reports no air flow sensor (it goes by pressure). Genesis's normal schedule: oil every 10,000 km or 12 months, spark plugs every 70,000 km. Recall 24V-191 (Canada 2024-158), 2019 to 2022: the left turbo's oil feed pipe can leak.");
        line("1. Say in plain words what the recording shows, and what looks normal.");
        line("2. List the likely causes, most likely first. For each, say which numbers support it and which do not.");
        line("3. Suggest checks that are free or cheap before any new parts, such as swapping a coil with another cylinder and recording again.");
        line("4. Say clearly if it is not safe to keep driving.");
        line("5. Ask the owner questions if something important is missing. Do not guess: a recording can show a symptom without showing its cause.");
        line("Never suggest driving hard to make the problem happen.");
        line("");
        line("WHAT THE OWNER SAYS");
        line("Problem chosen in the app: " + Recorder.KINDS[kind]);
        line(OWNER);
        line("");
        line("THE RECORDING");
        line("Started " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(wall)) + ", " + clock(length) + " long (minutes:seconds). It ended because: " + ended + ".");
        line(adapter ? "A Bluetooth OBD adapter was connected, so boost, fuel and misfire readings are included. They come from the engine computer."
                : "No OBD adapter was connected. There are NO misfire counts, boost, fuel trim or mixture readings: their absence says nothing about the car.");
        if (rows.isEmpty()) line("The engine was not running, so there are no readings.");
        line("");
        if (!rows.isEmpty()) {
            line("SUMMARY (lowest to highest)");
            range("Engine speed", Recorder.RPM, 0, " RPM");
            range("Speed", Recorder.KMH, 0, " km/h");
            range("Coolant", Recorder.COOLANT, 0, " C");
            range("Engine oil", Recorder.OIL, 0, " C");
            range("12V battery charge", Recorder.BATTERY, 0, " %");
            range("Boost (negative is vacuum)", Recorder.BOOST, 1, " psi");
            range("Long term fuel trim bank 1", Recorder.LONG1, 1, " %");
            range("Long term fuel trim bank 2", Recorder.LONG1 + 1, 1, " %");
            range("Total fuel trim bank 1", Recorder.TRIM1, 1, " %");
            range("Total fuel trim bank 2", Recorder.TRIM1 + 1, 1, " %");
            range("Mixture bank 1 (lambda, 1.00 is ideal, lower is richer)", Recorder.LAMBDA1, 2, "");
            range("Mixture bank 2", Recorder.LAMBDA1 + 1, 2, "");
            range("Intake air", 20, 0, " C");
            range("Catalytic converter", Recorder.CATALYST, 0, " C");
            range("Charging voltage", 19, 1, " V");
            range("Estimated wheel horsepower (rough)", Recorder.HP, 0, " hp");
            line("  For horsepower at the crank, divide by " + Obd.DRIVELINE + " (assumed 15% loss between engine and wheels).");
            if (adapter) line("Rich mixture under boost, and lambda up to 2 while coasting, are normal.");
            line("");
        }
        if (adapter) misfires();
        line("MOMENTS THE OWNER MARKED (\"It just happened\")");
        if (marks.isEmpty()) line("None.");
        for (int m : marks) {
            int i = -1;
            for (int k = 0; k < rows.size(); k++) if (rows.get(k)[0] <= m) i = k;
            line("- " + clock(m) + (i < 0 || m - rows.get(i)[0] > 5 ? "  engine off" : "  then: " + state(rows.get(i)) + ". Hardest moment in the 15 seconds before: " + state(hardest(i, AROUND)) + "."));
        }
        if (!marks.isEmpty()) line("People press the button some seconds after they feel it.");
        line("");
        line("WARNINGS THE APP GAVE");
        if (alerts.isEmpty()) line("None.");
        for (String a : alerts) line("- " + a);
        line("");
        codes(scans, dtc);
        table(adapter);
        return b.toString();
    }

    private void misfires() {
        line("MISFIRES DURING THE RECORDING, counted by the engine computer");
        int[] boosted = new int[6], other = new int[6];
        List<String> events = new ArrayList<>();
        int seen = 0;
        double[] last = {Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        for (int i = 0; i < rows.size(); i++) for (int c = 0; c < 6; c++) {
            double v = rows.get(i)[Recorder.MISFIRE + c];
            if (Double.isNaN(v)) continue;
            if (Double.isNaN(last[c])) seen++;
            int add = Double.isNaN(last[c]) || v < last[c] ? 0 : (int) (v - last[c]);
            last[c] = v;
            if (add == 0) continue;
            double[] h = hardest(i, BEFORE);
            if (h[Recorder.BOOST] > 2) boosted[c] += add; else other[c] += add;
            events.add("- " + clock(rows.get(i)[0]) + "  cylinder " + (c + 1) + ": +" + add + ". Hardest moment in the " + BEFORE + " seconds before: " + state(h));
        }
        if (seen == 0) { line("This engine did not report them."); line(""); return; }
        for (int c = 0; c < 6; c++) if (!Double.isNaN(last[c]))
            line("- Cylinder " + (c + 1) + ": " + (boosted[c] + other[c]) + (boosted[c] + other[c] == 0 ? "" : "  (" + boosted[c] + " around boost, " + other[c] + " at light load or idle)"));
        line("A few per cylinder on a drive are normal. Each cylinder is read about every 10 seconds, so the exact moment is not known.");
        int from = Math.max(0, events.size() - 25);
        if (!events.isEmpty()) line("When the counts went up" + (from > 0 ? " (last 25 of " + events.size() + ")" : "") + ":");
        for (String e : events.subList(from, events.size())) line(e);
        line("");
    }

    private void codes(List<Scan> scans, Dtc dtc) {
        line("TROUBLE CODES (the car checks itself after each engine start)");
        if (scans.isEmpty()) { line("No check recorded yet."); line(""); return; }
        Scan s = scans.get(0);
        line("Latest check, " + s.time.substring(0, 16) + ": " + (s.answered() == 0 ? "no control unit answered." : s.codeCount() == 0 ? "no codes in the " + s.answered() + " control units that answered." : s.codeCount() + " found."));
        if (s.time.compareTo(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(wall - 10 * 60000))) < 0)
            line("That was before this recording. The car has not checked itself since, so codes may have changed.");
        for (Scan.Unit u : s.units.values()) for (Scan.Code c : u.codes) line("- " + c.code + " (" + u.name + ", " + c.state + (c.lamp ? ", warning light requested" : "") + "): " + dtc.meaning(c.code));
        Map<String, String> old = new LinkedHashMap<>();
        for (int i = 1; i < scans.size() && i < 40; i++) for (Scan.Unit u : scans.get(i).units.values()) for (Scan.Code c : u.codes) {
            String k = c.code + " (" + u.name + ", " + c.state + "): " + dtc.meaning(c.code);
            if (!old.containsKey(k) && old.size() < 12) old.put(k, scans.get(i).time.substring(0, 16));
        }
        if (!old.isEmpty()) line("In earlier checks (last seen):");
        for (Map.Entry<String, String> e : old.entrySet()) line("- " + e.getValue() + "  " + e.getKey());
        line("");
    }

    /** Every second around marks and larger misfire jumps, wider steps elsewhere, never more than about 200 rows. */
    private void table(boolean adapter) {
        if (rows.isEmpty()) return;
        TreeSet<Integer> pick = new TreeSet<>();
        double[] last = new double[6];
        java.util.Arrays.fill(last, Double.NaN);
        List<int[]> spans = new ArrayList<>();
        for (int m : marks) spans.add(new int[] {m - AROUND, m + 5});
        for (double[] r : rows) for (int c = 0; c < 6; c++) {
            double v = r[Recorder.MISFIRE + c];
            if (v - last[c] >= 3) spans.add(new int[] {(int) r[0] - BEFORE, (int) r[0]});
            if (!Double.isNaN(v)) last[c] = v;
        }
        for (int step = 1; ; step++) {                  // coarser until it fits
            pick.clear();
            for (int i = 0; i < rows.size(); i++) for (int[] s : spans) if (rows.get(i)[0] >= s[0] && rows.get(i)[0] <= s[1] && i % step == 0) { pick.add(i); break; }
            if (pick.size() <= ROWS * 2 / 3) break;
        }
        int every = Math.max(1, (int) Math.ceil(rows.size() / (double) (ROWS - pick.size())));
        for (int i = 0; i < rows.size(); i += every) pick.add(i);
        line("READINGS (" + pick.size() + " of " + rows.size() + " seconds, closer together around marked moments and misfires; - means not measured)");
        line("Engine speed, speed, pedal, boost and hp are the highest within that second. mis1-6 are running misfire counts per cylinder.");
        line(adapter ? "time,rpm,km/h,pedal,coolant,oil,boost,trim1,trim2,lambda1,lambda2,wanted,timing,volts,mis1,mis2,mis3,mis4,mis5,mis6" : "time,rpm,km/h,pedal,brake,coolant,oil,battery,hp");
        for (int i : pick) {
            double[] r = rows.get(i);
            int[] c = adapter ? new int[] {1, 2, 3, 5, 6, 8, 11, 12, 15, 16, 17, 18, 19, 22, 23, 24, 25, 26, 27} : new int[] {1, 2, 3, 4, 5, 6, 7, 10};
            StringBuilder s = new StringBuilder(clock(r[0]));
            for (int k : c) s.append(',').append(n(r[k], k >= 15 && k <= 17 ? 2 : k == 8 || k == 19 ? 1 : 0));
            line(s.toString());
        }
    }
}
