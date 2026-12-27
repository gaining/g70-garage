package com.g70.obd;

import java.util.Locale;

/** One set of readings, and the text line that carries it from the root feed to the app. NaN or -1 means "not known". */
final class Live {
    boolean running, sim;
    double rpm = Double.NaN, speed = Double.NaN, pedal = Double.NaN, brake = Double.NaN, coolant = Double.NaN, oil = Double.NaN, odo = Double.NaN;
    double maxRpm = Double.NaN, maxSpeed = Double.NaN, maxCoolant = Double.NaN, maxOil = Double.NaN, best = Double.NaN, best60 = Double.NaN, outside = Double.NaN;
    // Only with a Bluetooth adapter. boost: psi above the outside air. hp: estimated at the wheels. trims: percent.
    double boost = Double.NaN, torque = Double.NaN, hp = Double.NaN, maxBoost = Double.NaN, maxHp = Double.NaN, long1 = Double.NaN, long2 = Double.NaN,
            trim1 = Double.NaN, trim2 = Double.NaN, fuel = Double.NaN, catalyst = Double.NaN, intake = Double.NaN;
    double topBoost = Double.NaN, topHp = Double.NaN;       // highest since the last reading; stays inside the feed
    double lambda1 = Double.NaN, lambda2 = Double.NaN, wanted = Double.NaN, timing = Double.NaN, volts = Double.NaN;     // only for recordings: stay inside the feed
    double roadHp = Double.NaN, maxRoadHp = Double.NaN;     // wheel horsepower worked out from the speed: needs no adapter
    double maxTorque = Double.NaN, roadTorque = Double.NaN, maxRoadTorque = Double.NaN;     // Nm at the engine: the adapter's peak, and worked out from the speed
    int adapter = 0, weight = Road.WEIGHT;
    final int[] misfires = {-1, -1, -1, -1, -1, -1};        // this drive, cylinder 1 to 6
    int battery = -1, range = -1, fuelLow = -1, washer = -1, brakeFluid = -1;
    final int[] tires = {-1, -1, -1, -1};      // front left, front right, rear left, rear right
    final int[] windows = {-1, -1, -1, -1};    // driver, passenger, rear left, rear right: 0 is closed

    /** The car sends temperatures as one byte, 0.75 degrees a step from -48. 0 and ff are not real readings. */
    static double temp(int b) { b &= 0xff; return b == 0 || b == 0xff ? Double.NaN : b * 0.75 - 48; }

    /** Outside temperature, only when the car's Celsius and Fahrenheit values agree: it reports 0 and 0 when it has none. */
    static double outside(int c, int f) { return c < -60 || c > 70 || Math.abs(c * 1.8 + 32 - f) > 2.5 ? Double.NaN : c; }

    /** The car's two-bit warning signals: 0 is fine, 1 and 2 are set, anything else means no information. */
    static boolean flagged(int v) { return v == 1 || v == 2; }

    /** The adapter's figure when there is one, because it does not mind hills. */
    double power() { return Double.isNaN(hp) ? roadHp : hp; }
    double maxPower() { return Double.isNaN(hp) ? maxRoadHp : maxHp; }

    double nm() { return Double.isNaN(hp) ? roadTorque : torque; }
    double maxNm() { return Double.isNaN(hp) ? maxRoadTorque : maxTorque; }

    String line() {
        double[] d = {rpm, speed, pedal, brake, coolant, oil, odo, maxRpm, maxSpeed, maxCoolant, maxOil, best, best60, outside,
                boost, torque, hp, maxBoost, maxHp, long1, long2, trim1, trim2, fuel, catalyst, intake, roadHp, maxRoadHp, maxTorque, roadTorque, maxRoadTorque};
        int[] n = {battery, range, fuelLow, washer, brakeFluid, tires[0], tires[1], tires[2], tires[3], windows[0], windows[1], windows[2], windows[3],
                adapter, misfires[0], misfires[1], misfires[2], misfires[3], misfires[4], misfires[5], weight};
        StringBuilder b = new StringBuilder("L5 ").append(running ? 1 : 0).append(' ').append(sim ? 1 : 0);
        for (double x : d) b.append(' ').append(Double.isNaN(x) || Double.isInfinite(x) ? "-" : String.format(Locale.US, "%.2f", x));
        for (int x : n) b.append(' ').append(x);
        return b.toString();
    }

    /** Null when the line is not a complete reading. */
    static Live parse(String s) {
        String[] p = s == null ? new String[0] : s.trim().split(" ");
        if (p.length != 55 || !p[0].equals("L5")) return null;
        try {
            Live l = new Live();
            l.running = p[1].equals("1");
            l.sim = p[2].equals("1");
            double[] d = new double[31];
            for (int i = 0; i < 31; i++) d[i] = p[3 + i].equals("-") ? Double.NaN : Double.parseDouble(p[3 + i]);
            l.rpm = d[0]; l.speed = d[1]; l.pedal = d[2]; l.brake = d[3]; l.coolant = d[4]; l.oil = d[5]; l.odo = d[6];
            l.maxRpm = d[7]; l.maxSpeed = d[8]; l.maxCoolant = d[9]; l.maxOil = d[10]; l.best = d[11]; l.best60 = d[12]; l.outside = d[13];
            l.boost = d[14]; l.torque = d[15]; l.hp = d[16]; l.maxBoost = d[17]; l.maxHp = d[18]; l.long1 = d[19]; l.long2 = d[20];
            l.trim1 = d[21]; l.trim2 = d[22]; l.fuel = d[23]; l.catalyst = d[24]; l.intake = d[25]; l.roadHp = d[26]; l.maxRoadHp = d[27]; l.maxTorque = d[28]; l.roadTorque = d[29]; l.maxRoadTorque = d[30];
            int[] n = new int[21];
            for (int i = 0; i < 21; i++) n[i] = Integer.parseInt(p[34 + i]);
            l.battery = n[0]; l.range = n[1]; l.fuelLow = n[2]; l.washer = n[3]; l.brakeFluid = n[4];
            System.arraycopy(n, 5, l.tires, 0, 4);
            System.arraycopy(n, 9, l.windows, 0, 4);
            l.adapter = n[13];
            System.arraycopy(n, 14, l.misfires, 0, 6);
            l.weight = n[20];
            return l;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
