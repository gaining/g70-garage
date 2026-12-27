package com.g70.obd;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * One check the car made of itself, rebuilt from the lines the listener service saved.
 * No Android and no I/O, so it can be tested on a PC.
 *
 * A line is "2026-01-01 10:00:00.000 m a7 00 04 59 02 ff 3f": time, direction (c = question from
 * the head unit, m = answer), control unit, length (payload + 1, two bytes), payload, checksum.
 */
final class Scan {
    static final class Code {
        final String code, state;
        final boolean now, lamp;
        Code(String code, String state, boolean now, boolean lamp) { this.code = code; this.state = state; this.now = now; this.lamp = lamp; }
    }

    enum Result { WAITING, NO_CODES, CODES, REFUSED, UNREADABLE }

    static final class Unit {
        final int id;
        final String name;
        Result result = Result.WAITING;
        final List<Code> codes = new ArrayList<>();
        Unit(int id) { this.id = id; this.name = name(id); }
    }

    private static final long GAP_MS = 60000;

    final String time;                              // first line, to the second
    final Map<Integer, Unit> units = new LinkedHashMap<>();
    private long last;

    private Scan(String time) { this.time = time; }

    /** Names from the head unit's own table (com.infobank: MiComDefine.TP_DEVICE_*), with bit 7 set as on the wire. */
    static String name(int id) {
        switch (id) {
            case 0xA7: return "Engine";
            case 0xA6: return "Transmission";
            case 0xA8: return "Brakes and stability";
            case 0xA1: return "Power steering";
            case 0xA2: return "Parking brake";
            case 0xA3: return "Airbags";
            case 0xA4: return "Tire pressure";
            case 0xA5: case 0xB8: return "Suspension";
            case 0x9F: return "Cruise control radar";
            case 0xA0: return "Front camera";
            case 0xB0: return "Body and tire pressure";
            case 0xB5: return "Driving assistance";
            case 0xB6: return "Parking assistance";
            case 0xB7: return "Rear corner radar";
            default: return String.format(Locale.US, "Control unit %02X", id);
        }
    }

    int codeCount() {
        int n = 0;
        for (Unit u : units.values()) n += u.codes.size();
        return n;
    }

    int answered() {
        int n = 0;
        for (Unit u : units.values()) if (u.result == Result.NO_CODES || u.result == Result.CODES) n++;
        return n;
    }

    /** Newest first. Lines that are damaged or about something else are skipped. */
    static List<Scan> parse(Iterable<String> lines) {
        List<Scan> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Scan s = null;
        for (String l : lines) {
            if (l.length() < 40 || l.charAt(10) != ' ' || l.charAt(23) != ' ' || !seen.add(l)) continue;
            long t = millis(l);
            char dir = l.charAt(24);
            int[] b = bytes(l.substring(26).trim());
            if (t < 0 || b == null || b.length < 5 || dir != 'c' && dir != 'm') continue;
            int id = b[0];
            boolean asks = dir == 'c' && (b[3] == 0x19 && b[4] == 0x02 || b[3] == 0x18);
            boolean answers = dir == 'm' && (b[3] == 0x59 || b[3] == 0x58 || b[3] == 0x7F);
            if (!asks && !answers) continue;
            // A new check: a long silence, a clock change, or a unit asked again after it had answered.
            Unit u = s == null ? null : s.units.get(id);
            boolean again = asks && u != null && u.result != Result.WAITING && u.result != Result.REFUSED;
            if (s == null || t - s.last > GAP_MS || t < s.last - GAP_MS || again) {
                if (!asks) continue;                // the tail of a check whose start was lost
                s = new Scan(l.substring(0, 19));
                out.add(s);
                u = null;
            }
            s.last = t;
            if (u == null) {
                if (!asks) continue;
                s.units.put(id, u = new Unit(id));
            }
            if (answers) answer(u, dir, b);
        }
        Collections.reverse(out);
        return out;
    }

    private static void answer(Unit u, char dir, int[] b) {
        if (!intact(dir, b)) {
            if (u.codes.isEmpty() && b[3] != 0x7F) u.result = Result.UNREADABLE;
            return;
        }
        int[] d = new int[b.length - 4];
        System.arraycopy(b, 3, d, 0, d.length);
        if (d[0] == 0x7F) {
            if (d.length > 2 && d[2] != 0x78 && u.result == Result.WAITING) u.result = Result.REFUSED;   // 78: still working on it
            return;
        }
        boolean uds = d[0] == 0x59;
        int from = uds ? 3 : 2, step = uds ? 4 : 3;
        if (uds && d[1] != 0x02) return;
        if (d.length < from || (d.length - from) % step != 0) { u.result = Result.UNREADABLE; return; }
        u.codes.clear();
        for (int i = from; i < d.length; i += step) {
            if (d[i] == 0 && d[i + 1] == 0) continue;
            String c = "PCBU".charAt(d[i] >> 6) + String.format(Locale.US, "%d%X%02X", d[i] >> 4 & 3, d[i] & 15, d[i + 1]);
            if (uds && d[i + 2] != 0) c += String.format(Locale.US, "-%02X", d[i + 2]);
            int st = d[i + step - 1];
            // The older KWP answer packs its status differently, so say only that the code is there.
            u.codes.add(!uds ? new Code(c, "Stored", false, false)
                    : new Code(c, (st & 1) != 0 ? "Happening now" : (st & 8) != 0 ? "Stored" : (st & 4) != 0 ? "Pending" : "Seen before",
                            (st & 1) != 0, (st & 0x80) != 0));
        }
        u.result = u.codes.isEmpty() ? Result.NO_CODES : Result.CODES;
    }

    private static int header(char dir) {
        return dir == 'c' ? 0xFF ^ 0xC7 ^ 0x40 ^ 0x80 ^ 0x40 : 0xFF ^ 0x40 ^ 0xC7 ^ 0x80 ^ 0xC0;
    }

    /** Length and checksum (XOR of the whole frame, header included): half an answer would be a wrong answer. */
    static boolean intact(char dir, int[] b) {
        if ((b[1] << 8 | b[2]) != b.length - 3) return false;
        int x = header(dir);
        for (int i = 0; i < b.length - 1; i++) x ^= b[i];
        return x == b[b.length - 1];
    }

    private static int[] bytes(String hex) {
        String[] p = hex.split(" +");
        int[] b = new int[p.length];
        try {
            for (int i = 0; i < p.length; i++) {
                if (p[i].length() != 2) return null;
                b[i] = Integer.parseInt(p[i], 16);
            }
        } catch (NumberFormatException e) { return null; }
        return b;
    }

    private static long millis(String l) {
        try {
            Calendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
            c.clear();
            c.set(Integer.parseInt(l.substring(0, 4)), Integer.parseInt(l.substring(5, 7)) - 1, Integer.parseInt(l.substring(8, 10)),
                    Integer.parseInt(l.substring(11, 13)), Integer.parseInt(l.substring(14, 16)), Integer.parseInt(l.substring(17, 19)));
            return c.getTimeInMillis() + Integer.parseInt(l.substring(20, 23));
        } catch (RuntimeException e) { return -1; }
    }

    /** Made-up check for the example screen, read by the same code as real data. */
    static List<Scan> example() {
        String t = "2026-01-01 09:00:0";
        List<String> l = new ArrayList<>();
        l.add(line(t + "0.100", 'c', 0xA7, 0x19, 2, 0x0D));
        l.add(line(t + "0.200", 'm', 0xA7, 0x59, 2, 0xFF, 0x04, 0x55, 0, 0xEC, 0x03, 0x01, 0, 0x2F));
        l.add(line(t + "1.100", 'c', 0xA6, 0x19, 2, 0x0D));
        l.add(line(t + "1.200", 'm', 0xA6, 0x59, 2, 0xFF));
        l.add(line(t + "2.100", 'c', 0xA8, 0x19, 2, 0x0C));
        l.add(line(t + "2.200", 'm', 0xA8, 0x59, 2, 0xCB, 0x50, 0x01, 0x1C, 0x08));
        l.add(line(t + "3.100", 'c', 0xA2, 0x19, 2, 0x0C));
        return parse(l);
    }

    static String line(String time, char dir, int id, int... d) {
        int n = d.length + 1, x = header(dir) ^ id ^ n >> 8 ^ n & 255;
        StringBuilder s = new StringBuilder(time + " " + dir + String.format(Locale.US, " %02x %02x %02x", id, n >> 8, n & 255));
        for (int v : d) { s.append(String.format(Locale.US, " %02x", v)); x ^= v; }
        return s.append(String.format(Locale.US, " %02x", x)).toString();
    }
}
