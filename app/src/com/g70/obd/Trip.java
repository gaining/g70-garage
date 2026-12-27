package com.g70.obd;

import java.util.Locale;

/** Peaks since the engine started, the drive's summary line and the 0-100 km/h and 0-60 mph timers. */
final class Trip {
    private long start, last, moving = -1;
    private double odo0 = Double.NaN, odo1 = Double.NaN, prevSpeed = Double.NaN;
    private long prevAt;
    double maxRpm = Double.NaN, maxSpeed = Double.NaN, maxCoolant = Double.NaN, maxOil = Double.NaN, best = Double.NaN, best60 = Double.NaN, maxBoost = Double.NaN, maxHp = Double.NaN, maxRoadHp = Double.NaN, maxTorque = Double.NaN, maxRoadTorque = Double.NaN;

    private static double max(double a, double b) { return Double.isNaN(a) ? b : Double.isNaN(b) ? a : Math.max(a, b); }

    void start(long now) {
        start = last = now;
        moving = -1;
        odo0 = odo1 = prevSpeed = maxRpm = maxSpeed = maxCoolant = maxOil = best = best60 = maxBoost = maxHp = maxRoadHp = maxTorque = maxRoadTorque = Double.NaN;
    }

    void step(Live l, long now) {
        last = now;
        if (Double.isNaN(odo0)) odo0 = l.odo;
        if (!Double.isNaN(l.odo)) odo1 = l.odo;
        maxRpm = max(maxRpm, l.rpm); maxSpeed = max(maxSpeed, l.speed); maxCoolant = max(maxCoolant, l.coolant); maxOil = max(maxOil, l.oil);
        maxBoost = max(maxBoost, l.topBoost); maxHp = max(maxHp, l.topHp); maxRoadHp = max(maxRoadHp, l.roadHp); maxTorque = max(maxTorque, l.torque); maxRoadTorque = max(maxRoadTorque, l.roadTorque);
        if (!Double.isNaN(l.speed)) {
            boolean gap = now - prevAt > 1500;              // too few readings to time anything
            if (l.speed < 1) moving = now;                  // the last moment it stood still
            else if (gap || l.speed < prevSpeed - 8) moving = -1;
            best60 = timed(SIXTY, best60, l.speed, now);
            best = timed(100, best, l.speed, now);
            if (l.speed >= 100) moving = -1;
            prevSpeed = l.speed;
            prevAt = now;
        }
        l.maxRpm = maxRpm; l.maxSpeed = maxSpeed; l.maxCoolant = maxCoolant; l.maxOil = maxOil; l.best = best; l.best60 = best60; l.maxBoost = maxBoost; l.maxHp = maxHp; l.maxRoadHp = maxRoadHp; l.maxTorque = maxTorque; l.maxRoadTorque = maxRoadTorque;
    }

    private static final double SIXTY = 60 / Units.MILE;

    /** The better of the time so far and a run that passes this speed right now. */
    private double timed(double goal, double so, double speed, long now) {
        if (moving < 0 || !(prevSpeed < goal) || speed < goal) return so;
        double at = prevAt + (now - prevAt) * (goal - prevSpeed) / (speed - prevSpeed), t = (at - moving) / 1000;
        return t > 2 && t < 60 && (Double.isNaN(so) || t < so) ? t : so;
    }

    double km() { return Double.isNaN(odo0) || Double.isNaN(odo1) ? 0 : odo1 - odo0; }
    long minutes() { return Math.round((last - start) / 60000.0); }

    private static String n(double v, String f) { return Double.isNaN(v) ? "-" : String.format(Locale.US, f, v); }

    /** when|minutes|km|top speed|top rpm|top coolant|top oil|0-100|top boost|top wheel hp|0-60 mph */
    String line(String when) {
        return when + "|" + minutes() + "|" + n(km(), "%.1f") + "|" + n(maxSpeed, "%.0f") + "|" + n(maxRpm, "%.0f") + "|" + n(maxCoolant, "%.0f") + "|" + n(maxOil, "%.0f") + "|" + n(best, "%.1f") + "|" + n(maxBoost, "%.1f") + "|" + n(Double.isNaN(maxHp) ? maxRoadHp : maxHp, "%.0f") + "|" + n(best60, "%.1f");
    }
}
