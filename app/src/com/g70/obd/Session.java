package com.g70.obd;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * One conversation with an ELM327-type adapter over any pair of streams. It first asks the engine computer what it
 * can answer, so engines with fewer readings and simple adapters still work. Only read requests (modes 01 and 06).
 * No Android, so it is tested on a PC against pretend adapters.
 */
final class Session {
    static final class WrongCar extends IOException { WrongCar() { super("that adapter is in another car"); } }

    private static final int[] FAST = {0x0B, 0x0C, 0x62}, SLOW = {0x34, 0x38, 0x44, 0x8E, 0x06, 0x07, 0x08, 0x09, 0x2F, 0x3C, 0x3D, 0x33, 0x63, 0x0F, 0x0E, 0x42};
    static final double OTHER_RPM = 400;
    static final long OTHER_MS = 6000;

    private final InputStream in;
    private final OutputStream out;
    private final long misfireEvery;
    /** A recording is running: read everything more often. */
    volatile boolean detail;
    private List<String> fast, slow;
    private final List<Integer> cylinders = new ArrayList<>();
    private int n, nextSlow, nextCylinder, misses;
    private long misfireAt, otherSince = -1;

    // Written by the talking thread, read by fill(), both under the lock.
    private boolean fresh;
    private long at;
    private double rpm = Double.NaN, map = Double.NaN, baro = Double.NaN, actual = Double.NaN, friction = Double.NaN, reference = Double.NaN;
    private double st1 = Double.NaN, lt1 = Double.NaN, st2 = Double.NaN, lt2 = Double.NaN, fuel = Double.NaN, cat = Double.NaN, cat1 = Double.NaN, intake = Double.NaN;
    private double lambda1 = Double.NaN, lambda2 = Double.NaN, wanted = Double.NaN, timing = Double.NaN, volts = Double.NaN;
    private double topBoost = Double.NaN, topHp = Double.NaN;
    private final int[] misfires = {-1, -1, -1, -1, -1, -1};

    Session(InputStream in, OutputStream out, long misfireEvery) { this.in = in; this.out = out; this.misfireEvery = misfireEvery; }

    static long now() { return System.nanoTime() / 1000000; }
    private static double max(double a, double b) { return Double.isNaN(a) ? b : Double.isNaN(b) ? a : Math.max(a, b); }
    private double boost() { return (map - baro) / Obd.PSI; }
    private double torque() { return Obd.torque(actual, friction, reference); }

    private void reset() throws IOException, InterruptedException {
        if (ask("ATZ", 5000).trim().isEmpty() && ask("ATZ", 5000).trim().isEmpty()) throw new IOException("it does not answer: not an ELM327 type adapter?");
        need("ATE0");
        ask("ATL0", 2000);
        ask("ATS0", 2000);                      // some copies refuse these two; the answers can be read either way
        need("ATH1");
        need("ATSP6");
    }

    /** Sets the adapter up and finds out what this engine can tell. */
    void open() throws IOException, InterruptedException {
        reset();
        boolean[] can = new boolean[256];
        for (int base = 0; base < 0xA0; base += 0x20) {
            String r = String.format(Locale.US, "01%02X", base);
            int[] a = Obd.answer(ask(r, 5000), r);
            if (a == null) a = Obd.answer(ask(r, 5000), r);
            if (a == null || a.length < 6) { if (base == 0) throw new IOException("the engine computer does not answer"); break; }
            for (int i = 0; i < 32; i++) if ((a[2 + i / 8] >> 7 - i % 8 & 1) != 0) can[base + 1 + i] = true;
            if (!can[base + 32]) break;
        }
        if (!can[0x0B] || !can[0x0C]) throw new IOException("this engine does not report boost");
        List<Integer> f = known(can, FAST), s = known(can, SLOW);
        fast = group(f, 3);
        slow = group(s, 3);
        if (!read(fast.get(0)) && !read(fast.get(0))) { fast = group(f, 1); slow = group(s, 1); }     // a simple copy: one reading a request
        int[] a = Obd.answer(ask("06A0", 1500), "06A0");
        if (a != null && a.length >= 6) for (int c = 0; c < 6; c++) if ((a[2 + (c + 1) / 8] >> 7 - (c + 1) % 8 & 1) != 0) cylinders.add(c);     // A2 is cylinder 1
        for (String r : slow) read(r);
        if (!can[0x33]) synchronized (this) { baro = 101; }
    }

    private void need(String c) throws IOException, InterruptedException { if (!ask(c, 2000).contains("OK")) throw new IOException("it did not accept " + c); }

    private static List<Integer> known(boolean[] can, int[] pids) {
        List<Integer> l = new ArrayList<>();
        for (int p : pids) if (can[p]) l.add(p);
        return l;
    }

    private static List<String> group(List<Integer> pids, int size) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < pids.size(); i += size) {
            StringBuilder b = new StringBuilder("01");
            for (int p : pids.subList(i, Math.min(pids.size(), i + size))) b.append(String.format(Locale.US, "%02X", p));
            l.add(b.toString());
        }
        return l;
    }

    /** One round. carRpm is the head unit's own engine speed, to notice an adapter that sits in another car. */
    void step(double carRpm) throws IOException, InterruptedException {
        boolean ok = true;
        for (String r : fast) ok &= read(r);
        long now = now();
        if (ok) {
            misses = 0;
            synchronized (this) {
                fresh = true;
                at = now;
                topBoost = max(topBoost, boost());
                topHp = max(topHp, Obd.wheelHp(torque(), rpm));
            }
            if (Double.isNaN(carRpm) || Math.abs(carRpm - rpm) < OTHER_RPM) otherSince = -1;
            else if (otherSince < 0) otherSince = now;
            else if (now - otherSince > OTHER_MS) throw new WrongCar();
        } else if (++misses >= 4) throw new IOException("no more answers");
        else if (misses == 2) reset();          // some copies get stuck on "no data" until they are restarted
        if ((++n % 4 == 0 || detail) && !slow.isEmpty()) read(slow.get(nextSlow++ % slow.size()));
        if (now >= misfireAt && !cylinders.isEmpty()) {
            misfireAt = now + (detail ? misfireEvery * 3 / 8 : misfireEvery);
            int c = cylinders.get(nextCylinder++ % cylinders.size());
            String r = String.format(Locale.US, "06%02X", 0xA2 + c);
            int v = Obd.misfires(Obd.answer(ask(r, 1500), r));
            if (v >= 0) synchronized (this) { misfires[c] = v; }
        }
    }

    /** False when there is nothing recent to add. */
    synchronized boolean fill(Live l) {
        if (!fresh || now() - at > 1500) return false;
        l.boost = boost(); l.torque = torque(); l.hp = Obd.wheelHp(l.torque, rpm);
        l.topBoost = topBoost; l.topHp = topHp;                 // since the last call, so slow calls miss no peak
        topBoost = topHp = Double.NaN;
        l.long1 = lt1; l.long2 = lt2; l.trim1 = lt1 + st1; l.trim2 = lt2 + st2;
        l.fuel = fuel; l.catalyst = cat; l.intake = intake;
        l.lambda1 = lambda1; l.lambda2 = lambda2; l.wanted = wanted; l.timing = timing; l.volts = volts;
        System.arraycopy(misfires, 0, l.misfires, 0, 6);
        return true;
    }

    private boolean read(String r) throws IOException, InterruptedException {
        int[] a = Obd.answer(ask(r, 1500), r);
        if (a == null) return false;
        synchronized (this) {
            for (int i = 2; i < r.length(); i += 2) {
                int pid = Integer.parseInt(r.substring(i, i + 2), 16), v = Obd.raw(a, pid);
                if (v < 0) continue;
                switch (pid) {
                    case 0x0B: map = v; break;
                    case 0x0C: rpm = v / 4.0; break;
                    case 0x62: actual = Obd.percent(v); break;
                    case 0x8E: friction = Obd.percent(v); break;
                    case 0x63: reference = v; break;
                    case 0x33: baro = v; break;
                    case 0x06: st1 = Obd.trim(v); break;
                    case 0x07: lt1 = Obd.trim(v); break;
                    case 0x08: st2 = Obd.trim(v); break;
                    case 0x09: lt2 = Obd.trim(v); break;
                    case 0x2F: fuel = v * 100 / 255.0; break;
                    case 0x0F: intake = v - 40; break;
                    case 0x34: lambda1 = Obd.lambda(v); break;
                    case 0x38: lambda2 = Obd.lambda(v); break;
                    case 0x44: wanted = Obd.lambda(v); break;
                    case 0x0E: timing = v / 2.0 - 64; break;
                    case 0x42: volts = v / 1000.0; break;
                    case 0x3C: cat = cat1 = Obd.catalyst(v); break;
                    case 0x3D: cat = max(cat1, Obd.catalyst(v)); break;     // the hotter bank
                }
            }
        }
        return true;
    }

    /** Sends one line and waits for the adapter's prompt. An empty text means it took too long. */
    private String ask(String c, int ms) throws IOException, InterruptedException {
        while (in.available() > 0) in.read();
        out.write((c + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder b = new StringBuilder();
        long end = now() + ms;
        while (now() < end) {
            if (in.available() == 0) { Thread.sleep(4); continue; }
            int x = in.read();
            if (x < 0) throw new IOException("it hung up");
            if (x == '>') return b.toString();
            if (b.length() < 2000) b.append((char) x);
        }
        out.write('\r');                        // stop whatever it is still doing
        out.flush();
        Thread.sleep(200);
        return "";
    }
}
