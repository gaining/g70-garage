package com.g70.obd;

/** Made-up readings for testing on a computer: "Feed sim". The app shows a banner while they are used. */
final class Sim implements Source {
    private final long t0 = System.currentTimeMillis();

    private final boolean adapter;

    Sim(boolean adapter) { this.adapter = adapter; }

    @Override public void read(Live l, boolean slow) {
        double t = (System.currentTimeMillis() - t0) / 1000.0, c = t % 60;
        l.sim = true;
        l.running = t > 3 && t < 150;
        l.speed = c < 15 ? 0 : c < 30 ? Math.floor((c - 15) * 8) : c < 45 ? 120 : (60 - c) * 8;
        int g = 1;
        while (g < 8 && Gear.rpm(g, l.speed) > (c < 30 ? 5800 : 2600)) g++;
        l.rpm = !l.running ? 0 : c < 15 ? 632 + 5 * Math.sin(t * 9) : Math.max(900, Gear.rpm(g, l.speed));
        l.pedal = c >= 15 && c < 30 ? 65 : c < 45 && c >= 30 ? 14 : 0;
        l.brake = c >= 45 ? 24 : 0;
        l.coolant = Math.min(118, 60 + t); l.oil = Math.min(96, 40 + t * 0.7);
        l.adapter = !adapter ? 0 : t < 6 ? 2 : 3;
        if (adapter && l.running && t > 6) {
            l.boost = l.topBoost = l.pedal > 50 ? Math.min(16, (c - 15) * 3 - 6) : l.pedal > 0 ? 1.5 : -9.4;
            l.torque = l.pedal > 50 ? 80 + (l.boost + 6) * 18 : l.pedal > 0 ? 110 : 6;
            l.hp = l.topHp = Obd.wheelHp(l.torque, l.rpm);
            l.long1 = 2.3; l.long2 = 0.8; l.trim1 = 2.3; l.trim2 = t > 70 ? 24 : 0.8; l.fuel = 48; l.catalyst = 490; l.intake = 41;
            for (int i = 0; i < 6; i++) l.misfires[i] = i == 1 && t > 30 ? 14 : 0;
        }
        l.outside = -3; l.odo = 48210.4 + t / 40; l.battery = 62; l.range = 238; l.fuelLow = 0; l.washer = t > 40 ? 1 : 0; l.brakeFluid = 0;
        for (int i = 0; i < 4; i++) l.tires[i] = i == 2 && t > 50 ? 1 : 0;
        for (int i = 0; i < 4; i++) l.windows[i] = i == 1 ? 1 : 0;
    }
}
