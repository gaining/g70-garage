package com.g70.obd;

/** Standard OBD-II answers and the sums made from them. No Android, so it can be tested on a PC. */
final class Obd {
    /** Share of engine power that reaches the wheels. A common estimate for an automatic with AWD, not a measurement. */
    static final double DRIVELINE = 0.85;
    static final double PSI = 6.894757;

    /**
     * The engine computer's answer to one request ("010B0C62"), without the CAN wrapping, or null.
     * The head unit talks to the same computer, and its answers can show up in between: those are skipped.
     */
    static int[] answer(String reply, String request) {
        int mode = Integer.parseInt(request.substring(0, 2), 16) + 0x40, first = Integer.parseInt(request.substring(2, 4), 16);
        int[] out = null;
        int have = 0, next = 1;
        for (String l : reply.split("[\r\n>]+")) {
            l = l.replace(" ", "").replace("\0", "");
            if (!l.startsWith("7E8") || l.length() < 7 || l.length() % 2 == 0) continue;
            int[] b = new int[(l.length() - 3) / 2];
            try { for (int i = 0; i < b.length; i++) b[i] = Integer.parseInt(l.substring(3 + 2 * i, 5 + 2 * i), 16); } catch (NumberFormatException e) { return null; }
            int kind = b[0] >> 4, n = b[0] & 15;
            if (kind == 0) {
                if (n < 2 || n >= b.length || b[1] != mode || b[2] != first) continue;
                int[] o = new int[n];
                System.arraycopy(b, 1, o, 0, n);
                return o;
            }
            if (kind == 1) {
                if (b.length < 8) return null;
                if (b[2] != mode || b[3] != first) continue;
                if (out != null) return null;
                out = new int[n << 8 | b[1]];
                have = Math.min(6, out.length);
                System.arraycopy(b, 2, out, 0, have);
            } else if (kind == 2 && out != null && have < out.length) {
                if (n != (next++ & 15)) return null;            // someone else's, or one was lost
                int c = Math.min(b.length - 1, out.length - have);
                System.arraycopy(b, 1, out, have, c);
                have += c;
            }
        }
        return out != null && have == out.length ? out : null;
    }

    private static int size(int pid) {
        switch (pid) {
            case 0x0C: case 0x3C: case 0x3D: case 0x42: case 0x44: case 0x59: case 0x63: return 2;
            case 0x34: case 0x38: return 4;
            case 0x06: case 0x07: case 0x08: case 0x09: case 0x0B: case 0x0E: case 0x0F: case 0x2F: case 0x33: case 0x62: case 0x8E: return 1;
            default: return 0;
        }
    }

    /** The raw value of one reading in a mode 01 answer, or -1. Of the oxygen sensors' four bytes, the first two are the mixture. */
    static int raw(int[] a, int pid) {
        if (a == null || a[0] != 0x41) return -1;
        for (int i = 1; i < a.length; ) {
            int n = size(a[i]);
            if (n == 0 || i + n >= a.length) return -1;
            if (a[i] == pid) return n == 1 ? a[i + 1] : a[i + 1] << 8 | a[i + 2];
            i += n + 1;
        }
        return -1;
    }

    /** Mode 06 misfire count of the current drive (test 0C) for one cylinder, or -1. */
    static int misfires(int[] a) {
        if (a == null || a[0] != 0x46) return -1;
        for (int i = 1; i + 8 < a.length; i += 9) if (a[i + 1] == 0x0C && a[i + 2] == 0x24) return a[i + 3] << 8 | a[i + 4];
        return -1;
    }

    static double trim(int raw) { return raw < 0 ? Double.NaN : raw * 100 / 128.0 - 100; }
    static double percent(int raw) { return raw < 0 ? Double.NaN : raw - 125; }
    /** Air to fuel compared with the ideal: 1 is ideal, below 1 is rich. */
    static double lambda(int raw) { return raw < 0 ? Double.NaN : raw / 32768.0; }
    static double catalyst(int raw) { return raw < 0 ? Double.NaN : raw / 10.0 - 40; }

    /** Torque at the crankshaft in Nm: what the engine makes, less its own friction. */
    static double torque(double actual, double friction, double reference) { return (actual - friction) * reference / 100; }

    /** The engine's own horsepower that belongs to a figure at the wheels. */
    static double crankHp(double wheel) { return wheel / DRIVELINE; }

    /** The engine torque in Nm that belongs to a figure at the wheels. None near idle, where it would mean nothing. */
    static double torqueFrom(double wheel, double rpm) { return rpm >= 1000 ? crankHp(wheel) * 7120.9 / rpm : Double.NaN; }

    /** Estimated horsepower at the wheels. Zero while the car pushes the engine. */
    static double wheelHp(double nm, double rpm) { return Double.isNaN(nm) || Double.isNaN(rpm) ? Double.NaN : Math.max(0, nm * rpm / 7120.9 * DRIVELINE); }
}
