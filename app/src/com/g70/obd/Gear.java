package com.g70.obd;

/**
 * The gear, worked out from engine speed and road speed: the head unit does not tell. For the 8-speed automatic of the
 * G70 3.3T; its ratios fit a recorded drive. No answer at walking pace, during a shift, or while the converter slips.
 * No Android, so it can be tested on a PC.
 */
final class Gear {
    private static final double[] RATIO = {3.665, 2.396, 1.610, 1.190, 1.000, 0.826, 0.643, 0.556};
    /** RPM for each km/h in a 1:1 gear: axle ratio and tire size together. */
    private static final double TOP = 29.7;
    private static final double NEAR = 0.05;        // the closest two gears are 15% apart
    private static final long STEADY = 400;
    private int seen, shown;
    private long since;

    /** 1 to 8, or 0 when the numbers do not fit a gear. */
    static int of(double rpm, double kmh) {
        if (!(kmh >= 10) || !(rpm >= 700)) return 0;
        for (int i = 0; i < RATIO.length; i++) if (Math.abs(rpm / kmh / (RATIO[i] * TOP) - 1) < NEAR) return i + 1;
        return 0;
    }

    static double rpm(int gear, double kmh) { return RATIO[gear - 1] * TOP * kmh; }

    /** Changes only after the numbers have agreed for a moment, so revs that sweep past a gear do not show it. */
    int step(double rpm, double kmh, long now) {
        int g = of(rpm, kmh);
        if (g != seen) { seen = g; since = now; }
        if (now - since >= STEADY) shown = g;
        return shown;
    }
}
