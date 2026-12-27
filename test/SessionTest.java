package com.g70.obd;

import java.io.*;
import java.util.*;

/** Talks to pretend adapters and engines. */
public class SessionTest {
    static int n, bad;
    static void is(String what, Object got, Object want) { n++; if (!String.valueOf(got).equals(String.valueOf(want))) { bad++; System.out.println("FAIL " + what + ": got " + got + ", want " + want); } }

    static class Fake extends Thread {
        final PipedInputStream toApp = new PipedInputStream(8192), fromApp = new PipedInputStream(8192);
        final PipedOutputStream write = new PipedOutputStream(toApp), appOut = new PipedOutputStream(fromApp);
        final Map<Integer, int[]> pids = new HashMap<>();
        final List<String> asked = Collections.synchronizedList(new ArrayList<String>());
        int cylinders = 6, most = 3; boolean spaces, noS0, noise, silent; volatile boolean dead;
        Fake() throws IOException { setDaemon(true);
            pids.put(0x0B, new int[] {200}); pids.put(0x0C, new int[] {0x5D, 0xC0}); pids.put(0x33, new int[] {98}); pids.put(0x62, new int[] {206}); pids.put(0x8E, new int[] {132}); pids.put(0x63, new int[] {2, 0x76});
            pids.put(0x06, new int[] {128}); pids.put(0x07, new int[] {131}); pids.put(0x08, new int[] {128}); pids.put(0x09, new int[] {129}); pids.put(0x2F, new int[] {123}); pids.put(0x3C, new int[] {0x14, 0xb1}); pids.put(0x3D, new int[] {0x14, 0x36}); pids.put(0x0F, new int[] {90}); }
        int[] mask(int base) { int[] m = new int[4]; for (int p = 1; p <= 32; p++) { boolean on = pids.containsKey(base + p); if (p == 32) for (int q : pids.keySet()) on |= q > base + 32; if (on) m[(p - 1) / 8] |= 128 >> (p - 1) % 8; } return m; }
        String frames(List<Integer> d) { StringBuilder b = new StringBuilder(); if (noise) b.append(f(0x10, 0x14, 0x62, 0xF1, 0x90, 0x41, 0x42, 0x43));
            if (d.size() < 8) { int[] x = new int[8]; Arrays.fill(x, 0xAA); x[0] = d.size(); for (int i = 0; i < d.size(); i++) x[i + 1] = d.get(i); return b + f(x); }
            int[] x = new int[8]; x[0] = 0x10; x[1] = d.size(); for (int i = 0; i < 6; i++) x[i + 2] = d.get(i); b.append(f(x));
            for (int i = 6, s = 1; i < d.size(); i += 7, s++) { x = new int[8]; Arrays.fill(x, 0xAA); x[0] = 0x20 | s & 15; for (int k = 0; k < 7 && i + k < d.size(); k++) x[k + 1] = d.get(i + k); b.append(f(x)); } return b.toString(); }
        String f(int... x) { StringBuilder b = new StringBuilder("7E8"); for (int v : x) b.append(spaces ? " " : "").append(String.format("%02X", v)); return b.append("\r").toString(); }
        String reply(String c) {
            if (c.equals("ATZ")) return "\r\rELM327 v2.1\r"; if (c.equals("ATS0") && noS0) return "?\r"; if (c.startsWith("AT")) return "OK\r"; if (dead) return "NO DATA\r";
            int mode = Integer.parseInt(c.substring(0, 2), 16); List<Integer> d = new ArrayList<>(); d.add(mode + 0x40);
            if (mode == 6) { int m = Integer.parseInt(c.substring(2), 16); d.add(m); if (m == 0xA0) { int[] k = new int[4]; for (int i = 1; i <= cylinders + 1; i++) k[(i - 1) / 8] |= 128 >> (i - 1) % 8; for (int v : k) d.add(v); return frames(d); }
                if (m < 0xA2 || m >= 0xA2 + cylinders) return "NO DATA\r"; for (int v : new int[] {0x0C, 0x24, 0, m == 0xA3 ? 14 : 0, 0, 0, 0xFF, 0xFF, m, 0x0B, 0x24, 1, 0x2B, 0, 0, 0xFF, 0xFF}) d.add(v); return frames(d); }
            int count = c.length() / 2 - 1; if (count > most) return "NO DATA\r";
            for (int i = 2; i < c.length(); i += 2) { int p = Integer.parseInt(c.substring(i, i + 2), 16); int[] v = p % 32 == 0 ? mask(p) : pids.get(p); if (v == null) continue; d.add(p); for (int q : v) d.add(q); }
            return d.size() == 1 ? "NO DATA\r" : frames(d); }
        @Override public void run() { try { StringBuilder b = new StringBuilder(); for (int x; (x = fromApp.read()) >= 0; ) { if (x != 13) { b.append((char) x); continue; } String c = b.toString(); b.setLength(0); if (c.isEmpty()) continue; asked.add(c); if (silent) continue; write.write((reply(c) + "\r>").getBytes()); write.flush(); } } catch (IOException e) { } }
    }

    static Live talk(Fake f, double rpm, int steps) throws Exception { f.start(); Session s = new Session(f.toApp, f.appOut, 0); s.open(); for (int i = 0; i < steps; i++) s.step(rpm); Live l = new Live(); return s.fill(l) ? l : null; }
    static String fails(Fake f, double rpm, int ms) throws Exception { try { f.start(); Session s = new Session(f.toApp, f.appOut, 0); s.open(); long t = Session.now(); while (Session.now() - t < ms) s.step(rpm); return "fine"; } catch (IOException e) { return e.getClass().getSimpleName() + ": " + e.getMessage(); } }
    static String f(double v) { return String.format(Locale.US, "%.1f", v); }
    static String all(Live l) { return f(l.boost) + " " + f(l.torque) + " " + f(l.hp) + " " + f(l.trim1) + " " + f(l.trim2) + " " + f(l.fuel) + " " + f(l.catalyst) + " " + f(l.intake) + " " + Arrays.toString(l.misfires); }

    public static void main(String[] x) throws Exception {
        String full = "14.8 466.2 333.9 2.3 0.8 48.2 489.7 50.0 [0, 14, 0, 0, 0, 0]";
        Fake a = new Fake(); is("like the car's own", all(talk(a, 6000, 20)), full);
        for (String c : a.asked) is("only reads: " + c, c.matches("AT(Z|E0|L0|S0|H1|SP6)|01.*|06.*"), true);
        a = new Fake(); a.most = 1; is("one reading a request", all(talk(a, 6000, 20)), full);
        a = new Fake(); a.spaces = a.noS0 = true; is("spaces that will not go away", all(talk(a, 6000, 20)), full);
        a = new Fake(); a.noise = true; is("the head unit talking too", talk(a, 6000, 20).boost > 14, true);
        a = new Fake(); a.cylinders = 4; is("four cylinders", Arrays.toString(talk(a, 6000, 20).misfires), "[0, 14, 0, 0, -1, -1]");
        a = new Fake(); a.pids.remove(0x62); a.pids.remove(0x63); a.pids.remove(0x8E); Live l = talk(a, 6000, 20); l.roadHp = 200; is("no torque reading: falls back", f(l.boost) + " " + l.hp + " " + l.power(), "14.8 NaN 200.0");
        a = new Fake(); a.pids.remove(0x33); is("no outside pressure", f(talk(a, 6000, 20).boost), "14.4");
        a = new Fake(); a.pids.remove(0x0B); is("no pressure sensor", fails(a, 6000, 50), "IOException: this engine does not report boost");
        a = new Fake(); a.dead = true; is("engine off", fails(a, 6000, 50), "IOException: the engine computer does not answer");
        final String[] r = new String[3]; Thread[] t = new Thread[3];
        for (int i = 0; i < 3; i++) { final int k = i; t[i] = new Thread() { @Override public void run() { try { Fake q = new Fake(); if (k == 0) q.silent = true; r[k] = fails(q, k == 1 ? 800 : k == 2 ? 6100 : Double.NaN, 7500); } catch (Exception e) { r[k] = "" + e; } } }; t[i].start(); }
        for (Thread q : t) q.join();
        is("not an adapter", r[0], "IOException: it does not answer: not an ELM327 type adapter?"); is("someone else's car", r[1], "WrongCar: that adapter is in another car"); is("own car keeps going", r[2], "fine");
        a = new Fake(); a.start(); Session s = new Session(a.toApp, a.appOut, 0); s.open(); s.step(6000); a.dead = true; String e = ""; try { for (int i = 0; i < 9; i++) s.step(6000); } catch (IOException z) { e = z.getMessage(); } is("stops answering", e, "no more answers");
        System.out.println(n - bad + "/" + n + " passed"); if (bad > 0) System.exit(1);
    }
}
