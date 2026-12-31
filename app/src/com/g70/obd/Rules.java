package com.g70.obd;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Decides when a reading deserves a warning. Limits are general ones for turbo petrol engines, not Genesis figures. */
final class Rules {
    static final int INFO = 0, WARN = 1, STOP = 2;
    static final double COOLANT_WARN = 113, COOLANT_STOP = 120, OIL_WARN = 130, OIL_STOP = 140, OIL_COLD = 60, COLD_RPM = 3500, IDLE_SPREAD = 60, CLIMB_FROM = 110;
    static final int BATTERY_LOW = 50, MISFIRES = 10;
    static final double TRIM = 20, CATALYST = 900;

    static final class Alert {
        final int level; final String text;
        Alert(int level, String text) { this.level = level; this.text = text; }
    }

    private final Map<String, Long> since = new HashMap<>();
    private final Set<String> told = new HashSet<>();
    private final Deque<double[]> coolant = new ArrayDeque<>(), idle = new ArrayDeque<>();
    private final int[] misfires0 = {-1, -1, -1, -1, -1, -1};
    private boolean wasRunning;
    private List<Alert> out;

    /** Tells once when a condition has held for some time; it can tell again only after "clear" was true, or a new engine start. */
    private void when(String id, boolean on, boolean clear, long now, long hold, int level, String text) {
        if (clear) told.remove(id);
        if (!on) { since.remove(id); return; }
        Long s = since.get(id);
        if (s == null) since.put(id, s = now);
        if (now - s >= hold && told.add(id)) out.add(new Alert(level, text));
    }

    private static String c(double t) { return Math.round(t) + " °C"; }

    List<Alert> step(Live l, long now) {
        out = new ArrayList<>();
        if (l.running && !wasRunning) { told.clear(); since.clear(); coolant.clear(); idle.clear(); java.util.Arrays.fill(misfires0, -1); }
        wasRunning = l.running;
        if (!l.running) return out;

        when("coolant2", l.coolant >= COOLANT_STOP, l.coolant < 110, now, 2000, STOP,
                "Engine overheating: coolant " + c(l.coolant) + ". Pull over safely and switch off. Do not open the coolant cap while hot.");
        when("coolant1", l.coolant >= COOLANT_WARN && l.coolant < COOLANT_STOP, l.coolant < 107, now, 5000, WARN,
                "Coolant is hot: " + c(l.coolant) + ". Ease off and watch it.");
        when("oil2", l.oil >= OIL_STOP, l.oil < 125, now, 2000, STOP, "Engine oil is very hot: " + c(l.oil) + ". Slow down and let it cool.");
        when("oil1", l.oil >= OIL_WARN && l.oil < OIL_STOP, l.oil < 122, now, 5000, WARN, "Engine oil is hot: " + c(l.oil) + ". Ease off for a while.");
        when("cold", l.oil < OIL_COLD && l.rpm > COLD_RPM, false, now, 800, WARN, "Oil is still cold (" + c(l.oil) + "). Go easy until it reaches " + c(OIL_COLD) + ".");

        if (!Double.isNaN(l.coolant)) {
            coolant.add(new double[] {now, l.coolant});
            while (now - coolant.peek()[0] > 60000) coolant.remove();
            double low = l.coolant;
            for (double[] x : coolant) low = Math.min(low, x[1]);
            // Recorded normal drives swing between 88 and 107 °C as the fans and thermostat work, so this starts above that.
            when("climb", l.coolant >= CLIMB_FROM && l.coolant - low >= 8, false, now, 2000, WARN, "Coolant is climbing fast: now " + c(l.coolant) + ". Watch the temperature.");
        }

        // Rough idle: warm engine, standing still, foot off the pedal for 8 s, then 20 s of readings.
        boolean idling = l.speed == 0 && l.pedal == 0 && l.coolant >= 80 && l.rpm > 300;
        if (!idling) { since.remove("idling"); idle.clear(); }
        else {
            Long s = since.get("idling");
            if (s == null) since.put("idling", s = now);
            if (now - s >= 8000) idle.add(new double[] {now, l.rpm});
            while (!idle.isEmpty() && now - idle.peek()[0] > 20000) idle.remove();
            if (idle.size() >= 10 && now - idle.peek()[0] >= 18000) {
                double sum = 0, sq = 0;
                for (double[] x : idle) sum += x[1];
                double mean = sum / idle.size();
                for (double[] x : idle) sq += (x[1] - mean) * (x[1] - mean);
                double spread = Math.sqrt(sq / idle.size());
                when("rough", spread > IDLE_SPREAD, false, now, 10000, WARN, "The idle is rougher than normal. If it keeps doing this, have it looked at.");
            }
        }

        // The first count seen may still be the last drive's, so only an increase says anything.
        for (int i = 0; i < 6; i++) {
            int m = l.misfires[i];
            if (m < 0) continue;
            if (misfires0[i] < 0 || m < misfires0[i]) misfires0[i] = m;
            when("misfire" + i, m - misfires0[i] >= MISFIRES, false, now, 0, WARN, "Cylinder " + (i + 1) + " is misfiring. Ease off. If the check engine light flashes, stop as soon as it is safe.");
        }
        for (int i = 0; i < 2; i++) {
            double t = i == 0 ? l.trim1 : l.trim2;
            when("trim" + i, l.coolant >= 75 && Math.abs(t) >= TRIM, Math.abs(t) < 12, now, 30000, WARN, "Fuel trim is " + (t > 0 ? "+" : "") + Math.round(t) + "% on bank " + (i + 1)
                    + (t > 0 ? ": the engine is adding a lot of fuel. Look for an air leak or low fuel pressure." : ": the engine is removing a lot of fuel. Look for a leaking injector or a bad sensor."));
        }
        when("catalyst", l.catalyst >= CATALYST, l.catalyst < 800, now, 8000, WARN, "The catalytic converter is very hot: " + c(l.catalyst) + ". Ease off for a while.");

        when("battery", l.battery >= 0 && l.battery < BATTERY_LOW, false, now, 60000, WARN, "12V battery is low: " + l.battery + "%. A longer drive helps; if it returns, have the battery tested.");
        when("brake", Live.flagged(l.brakeFluid), l.brakeFluid == 0, now, 3000, STOP, "The car reports low brake fluid. Stop when safe and check it before driving on.");
        when("fuel", Live.flagged(l.fuelLow), l.fuelLow == 0, now, 3000, INFO, "Fuel is low.");
        when("washer", Live.flagged(l.washer), l.washer == 0, now, 3000, INFO, "Washer fluid is low.");
        String[] n = {"front left", "front right", "rear left", "rear right"};
        for (int i = 0; i < 4; i++)
            when("tire" + i, Live.flagged(l.tires[i]), l.tires[i] == 0, now, 3000, WARN, "The car reports a tire pressure problem: " + n[i] + ".");
        return out;
    }
}
