package com.g70.obd;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Wheel horsepower without an adapter: the force that speeds the car up, plus air drag and rolling resistance, times
 * speed. It cannot see hills or wind, so it is for a flat road. No Android, so it can be tested on a PC.
 */
final class Road {
    static final int WEIGHT = 1900;             // kg, a G70 3.3T AWD with a driver and some fuel
    /** Spinning wheels and shafts count as 5% extra weight. Drag area and rolling resistance are typical for this size of car. */
    private static final double SPIN = 1.05, DRAG_AREA = 0.65, ROLL = 0.012, AIR = 1.2, WATTS = 745.7;
    private static final long WINDOW = 2000;
    /** Average engine speed over the same two seconds, so that a shift does not upset the torque. */
    double rpm = Double.NaN;
    private final Deque<double[]> points = new ArrayDeque<>();

    /** NaN until there are enough readings, or while braking. */
    double step(double kmh, double brake, int kg, long now) { return step(kmh, brake, kg, now, Double.NaN); }

    double step(double kmh, double brake, int kg, long now, double revs) {
        rpm = Double.NaN;
        if (Double.isNaN(kmh) || brake > 1) { points.clear(); return Double.NaN; }
        if (!points.isEmpty() && now - points.peekLast()[0] > 400) points.clear();
        points.add(new double[] {now, kmh / 3.6, revs});
        while (now - points.peek()[0] > WINDOW) points.remove();
        if (points.size() < 8 || now - points.peek()[0] < WINDOW * 0.6) return Double.NaN;
        // The slope of a straight line through the last two seconds evens out the steps in the speed reading.
        double t0 = 0, v0 = 0, tt = 0, tv = 0, r = 0;
        for (double[] p : points) { t0 += p[0]; v0 += p[1]; r += p[2]; }
        rpm = r / points.size();
        t0 /= points.size(); v0 /= points.size();
        for (double[] p : points) { tt += (p[0] - t0) * (p[0] - t0); tv += (p[0] - t0) * (p[1] - v0); }
        return hp(v0, tv / tt * 1000, kg);
    }

    /** v in m/s, a in m/s2. Standing still or slowing down gives 0. */
    static double hp(double v, double a, int kg) {
        if (v < 2 || a < 0.05) return 0;
        return Math.max(0, (kg * SPIN * a + kg * 9.81 * ROLL + 0.5 * AIR * DRAG_AREA * v * v) * v / WATTS);
    }
}
