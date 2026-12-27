package com.g70.obd;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class HelpTest {
    static int n, bad;
    static void is(String what, Object got, Object want) { n++; if (!String.valueOf(got).equals(String.valueOf(want))) { bad++; System.out.println("FAIL " + what + ": got " + got + ", want " + want); } }
    static void has(String what, String s, String part) { n++; if (s == null || !s.contains(part)) { bad++; System.out.println("FAIL " + what + ": no \"" + part + "\""); } }

    static List<String> record(boolean adapter, int seconds, boolean stop) {
        Recorder r = new Recorder(0, 1798338950000L, 1000);
        for (int i = 0; i < seconds * 5; i++) {
            long t = 1000 + i * 200; double s = i / 5.0;
            Live l = new Live(); l.running = true; boolean pull = s % 100 > 90;
            l.rpm = pull ? 5500 : 1500; l.speed = 60; l.pedal = pull ? 72 : 15; l.coolant = 90; l.oil = 70; l.battery = 60;
            if (adapter) { l.boost = pull ? 12 : -8; l.lambda1 = pull ? 0.78 : 1; l.trim1 = 3; l.long1 = 3; l.volts = 14.3; for (int c = 0; c < 6; c++) l.misfires[c] = c == 1 ? 10 * (int) ((s + 5) / 100) : 0; }
            r.step(l, t);
            if (i == 480) r.mark(t);
            if (i == 485) r.alert("Oil is cold, take care", t);
        }
        if (stop) r.end("the owner stopped it", 1000 + seconds * 1000);
        return Arrays.asList(r.take().split("\n"));
    }

    static String get(String u, String path, String method) throws Exception {
        URL x = new URL(u); Socket s = new Socket(x.getHost(), x.getPort()); s.setSoTimeout(5000);
        s.getOutputStream().write((method + " " + path + " HTTP/1.1\r\nHost: x\r\n\r\n").getBytes());
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; for (int k; (k = s.getInputStream().read(b)) > 0; ) o.write(b, 0, k); s.close();
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    static double peak(double hp, double hz, double phase) {       // constant power, whole km/h, a reading that changes hz times a second
        Road r = new Road(); double v = 60 / 3.6, top = 0, shown = 60; long next = 0; double t = phase;
        for (long ms = 0; ms < 9000; ms += 10) {
            double drag = 1900 * 9.81 * 0.012 + 0.5 * 1.2 * 0.65 * v * v; v += (hp * 745.7 / v - drag) / (1900 * 1.05) * 0.01;
            t += 0.01; if (t >= 1 / hz) { t = 0; shown = Math.floor(v * 3.6); }
            if (ms % 100 == 0) { double p = r.step(shown, 0, 1900, ms); if (p > top) top = p; }
        }
        return top;
    }

    public static void main(String[] a) throws Exception {
        if (a.length == 2) { boolean[][] q = Qr.make(a[0].getBytes("UTF-8"), Integer.parseInt(a[1])); StringBuilder b = new StringBuilder(); for (boolean[] r : q) { for (boolean x : r) b.append(x ? 1 : 0); b.append('\n'); } System.out.print(b); return; }
        Dtc dtc = new Dtc(new FileInputStream("app/assets/codes.txt"));
        List<String> l = record(true, 1200, true);
        is("a line a second", l.stream().filter(x -> x.startsWith("r,")).count(), 1200L);
        String r = Report.make(l, Scan.example(), dtc);
        has("cylinder", r, "- Cylinder 2: 120  (120 around boost, 0 at light load or idle)"); has("others", r, "- Cylinder 1: 0\n");
        has("mark", r, "- 1:36  then: RPM 5500"); has("alert keeps its commas", r, "- 1:36  Oil is cold, take care".replace("1:36", "1:37"));
        has("length", r, "20:00 long"); has("kind", r, "Shaking or misfire"); has("owner", r, Report.OWNER); has("codes", r, "TROUBLE CODES"); has("old check is called old", r, "That was before this recording"); is("a fresh one is not", Report.make(Arrays.asList(new Recorder(0, 1767276000000L - 86400000L * 3, 0).take().split("\n")), Scan.example(), dtc).contains("That was before"), false);
        is("rows fit", r.split("\n").length < 330, true); is("size", r.length() < 40000, true);
        for (String s : r.split("READINGS")[1].split("\n")) if (s.matches("\\d+:.*")) { is("row width", s.split(",", -1).length, 20); break; }
        String no = Report.make(record(false, 300, false), new ArrayList<Scan>(), dtc);
        has("says there is no adapter", no, "NO misfire counts"); is("no misfire part", no.contains("MISFIRES DURING"), false); has("power loss", no, "switched off or restarted"); has("no check", no, "No check recorded yet");
        is("no NaN", (r + no).contains("NaN"), false);
        List<String> cut = new ArrayList<>(record(true, 60, false)); cut.set(cut.size() - 1, "r,59,55"); has("cut line", Report.make(cut, new ArrayList<Scan>(), dtc), "0:58 long");
        has("engine off", Report.make(Arrays.asList(new Recorder(3, 1, 0).take().split("\n")), new ArrayList<Scan>(), dtc), "engine was not running");
        is("not a recording", Report.make(Arrays.asList("x"), new ArrayList<Scan>(), dtc), null); is("empty", Report.make(new ArrayList<String>(), new ArrayList<Scan>(), dtc), null);
        String dense = Report.make(dense(), new ArrayList<Scan>(), dtc); is("many marks still fit", dense.split("\n").length < 420, true);
        Recorder o = new Recorder(0, 1, 0); is("goes on", o.over(60000), null); has("engine off stops it", o.over(Recorder.IDLE_MS + 1), "engine was off"); has("limit", o.over(Recorder.MAX_MS + 1), "90 minutes");

        Share s = new Share(InetAddress.getByName("127.0.0.1"), r + "<script>&", "a,b\n1,2\n"); String u = s.url(), p = new URL(u).getPath();
        is("short enough for the code", "http://192.168.100.100:65535/12345678/".length() <= 62, true);
        is("not opened", s.opened, false); has("wrong address", get(u, "/", "GET"), "404"); has("post", get(u, p, "POST"), "405"); is("still not opened", s.opened, false);
        String h = get(u, p, "GET"); has("page", h, "200 OK"); has("escaped", h, "&lt;script&gt;&amp;"); is("opened", s.opened, true);
        has("report", get(u, p + "report.txt", "GET"), "HELP ME"); has("data", get(u, p + "data.csv", "GET"), "1,2");
        s.close(); for (int i = 0; i < 20; i++) { String z; try { z = get(u, p, "GET"); } catch (IOException e) { z = ""; } is("nothing after closing", z, ""); }

        has("automatic", Report.make(Arrays.asList(new Recorder(Recorder.AUTO, 5, 0).take().split("\n")), new ArrayList<Scan>(), dtc), "recorded automatically"); is("seconds", Report.seconds(l), 1200);
        long now = 1800000000000L, day = 86400000L;
        List<String> logs = new ArrayList<>(); List<Long> small = new ArrayList<>(), big = new ArrayList<>();
        for (int i = 0; i < 9; i++) { logs.add("drive-" + (now - i * day)); logs.add("help-" + (now - i * day - 1)); }
        logs.add("drive-1400000000000");
        for (String x : logs) { small.add(100L); big.add(x.startsWith("drive") ? 10L << 20 : 1L); }
        is("a week", Recorder.old(logs, small, now), Arrays.asList("help-" + (now - 5 * day - 1), "help-" + (now - 6 * day - 1), "help-" + (now - 7 * day - 1), "drive-" + (now - 8 * day), "help-" + (now - 8 * day - 1)));
        is("room", Recorder.old(logs, big, now).contains("drive-" + (now - 2 * day)) + " " + Recorder.old(logs, big, now).contains("drive-" + (now - day)) + " " + Recorder.old(logs, big, now).contains("help-" + (now - 4 * day - 1)), "true false false");
        double worst = 0, low = 999; for (double hp : new double[] {150, 300}) for (double hz : new double[] {5, 10}) for (double ph = 0; ph < 0.1; ph += 0.02) { double e = peak(hp, hz, ph) / hp; worst = Math.max(worst, e); low = Math.min(low, e); }
        System.out.printf("wheel hp peak against the truth: %.3f to %.3f%n", low, worst); is("peak within 6%", worst < 1.06 && low > 0.94, true);
        if (a.length == 1) { try (Writer w = new FileWriter(a[0])) { w.write(r); } }
        System.out.println("HelpTest " + (n - bad) + "/" + n); if (bad > 0) System.exit(1);
    }
    static List<String> dense() { List<String> l = new ArrayList<>(record(true, 3600, true)); for (int i = 0; i < 100; i++) l.add("m," + i * 36); return l; }
}
