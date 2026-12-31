package com.g70.obd;

import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs as root from svc/feed.sh. Reads the car once a second, or ten times a second while the app is
 * on screen, hands the readings to the app through a local socket, and raises warnings.
 * Each drive's readings are kept for a week, unless the owner turned that off on the Help page.
 */
public final class Feed {
    static final String SOCKET = "g70.obd.live";
    static final File DIR = new File("/data/nemesis/g70-obd");
    private static final int KEEP = 200;

    private static volatile String line = new Live().line();
    private static volatile double odo = Double.NaN;
    private static final AtomicInteger clients = new AtomicInteger();
    private static volatile int weight = Road.WEIGHT;
    private static volatile Elm elm;
    private static final Care care = new Care();
    private static final Object help = new Object();
    private static final int SHORTEST = 60;
    private static boolean auto;                    // the recording started by itself; under the help lock
    private static Recorder recorder;               // under the help lock
    private static Dtc dtc;

    static int today() {
        Calendar c = Calendar.getInstance();
        return (int) Math.floor((c.getTimeInMillis() + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)) / 86400000.0);
    }

    private static String clock() { return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()); }

    static List<String> lines(File f) throws IOException {
        List<String> l = new ArrayList<>();
        if (!f.exists()) return l;
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        try { for (String s; (s = r.readLine()) != null; ) l.add(s); } finally { r.close(); }
        return l;
    }

    /** Written beside the old file, then swapped in, so losing power cannot leave half a file. */
    private static synchronized void write(String name, String text) throws IOException {
        File f = new File(DIR, name), t = new File(DIR, name + ".new");
        FileOutputStream o = new FileOutputStream(t);
        try { o.write(text.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
        t.setReadable(true, false);
        if (!t.renameTo(f)) throw new IOException("cannot replace " + f);
    }

    private static void append(String name, String s) throws IOException {
        List<String> l = lines(new File(DIR, name));
        l.add(s);
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, l.size() - KEEP); i < l.size(); i++) b.append(l.get(i)).append('\n');
        write(name, b.toString());
    }

    /** Adds the last drive's turbo message check to turbo.log. Also used at the start, for a drive that lost power. */
    private static void fileTurbo() throws IOException {
        File now = new File(DIR, "turbo.now");
        List<String> l = lines(new File(DIR, "turbo.log")), add = lines(now);
        if (add.isEmpty()) return;
        l.addAll(add);
        StringBuilder b = new StringBuilder();
        for (String s : l.subList(Math.max(0, l.size() - 1500), l.size())) b.append(s).append('\n');
        write("turbo.log", b.toString());
        now.delete();
    }

    private static void warn(Rules.Alert a) {
        try {
            synchronized (help) { if (recorder != null) recorder.alert(a.text, SystemClock.elapsedRealtime()); }
            append("alerts.log", clock() + "|" + a.level + "|" + a.text);
            if (a.level == Rules.INFO || new File(DIR, "quiet").exists() && a.level != Rules.STOP) return;
            // 32: also when the app has not been opened since it was installed.
            Process p = Runtime.getRuntime().exec(new String[] {"/system/bin/am", "broadcast", "-f", "32", "-n", "com.g70.obd/.AlertReceiver", "--ei", "level", "" + a.level, "--es", "text", a.text});
            p.getOutputStream().close();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            while (r.readLine() != null) { /* let it finish */ }
            r.close();
        } catch (IOException e) {
            System.out.println("warning not shown: " + e);
        }
    }

    private static int heavy(int kg) { return Math.max(1200, Math.min(2600, kg)); }

    private static final String REC = "help.rec", NOW = "help.now";

    static long size(File dir, String name) { return new File(dir, name + ".txt").length() + new File(dir, name + ".csv").length(); }

    private static void tidy() {
        List<String> all = recordings(DIR);
        List<Long> sizes = new ArrayList<>();
        for (String s : all) sizes.add(size(DIR, s));
        for (String s : Recorder.old(all, sizes, System.currentTimeMillis())) drop(s);
    }

    /** The names of finished recordings without their ending, newest first: help- was asked for, drive- was automatic. */
    static List<String> recordings(File dir) {
        List<String> l = new ArrayList<>();
        String[] n = dir.list();
        if (n != null) for (String s : n) if (s.matches("(help|drive)-[0-9]{10,}\\.txt")) l.add(s.substring(0, s.length() - 4));
        java.util.Collections.sort(l, new java.util.Comparator<String>() { @Override public int compare(String a, String b) { return Long.compare(Recorder.time(b), Recorder.time(a)); } });
        return l;
    }

    private static void drop(String name) { new File(DIR, name + ".txt").delete(); new File(DIR, name + ".csv").delete(); }

    /** Adds what is new to the recording. Called under the help lock. */
    private static void save() throws IOException {
        String s = recorder.take();
        if (s.isEmpty()) return;
        File f = new File(DIR, REC);
        FileOutputStream o = new FileOutputStream(f, true);
        try { o.write(s.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
    }

    /** Turns the saved recording into a report. Also used at the start, for one that lost power. Called under the help lock. */
    private static void finish() throws IOException {
        File f = new File(DIR, REC);
        List<String> l = lines(f);
        new File(DIR, NOW).delete();
        String report = null;
        try { report = Report.make(l, Scan.parse(lines(new File(DIR, "scan.log"))), dtc); }
        catch (RuntimeException e) { System.out.println("report: " + e); }
        String[] head = report == null ? null : l.get(0).split(",");
        boolean self = head != null && head[2].equals("" + Recorder.AUTO);
        if (report == null || self && Report.seconds(l) < SHORTEST) { f.delete(); return; }
        String name = (self ? "drive-" : "help-") + head[1];
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Recorder.COLUMNS.length; i++) b.append(i == 0 ? "" : ",").append(Recorder.COLUMNS[i]);
        b.append('\n');
        for (String s : l) if (s.startsWith("r,")) b.append(s, 2, s.length()).append('\n');
        write(name + ".csv", b.toString());
        write(name + ".txt", report);
        f.delete();
        tidy();
    }

    private static void stop(String why) throws IOException {
        recorder.end(why, SystemClock.elapsedRealtime());
        try { save(); } finally { recorder = null; }
        finish();
    }

    /** The Help page's commands. The answer is shown to the driver unless it is "ok". */
    private static String help(String s) throws IOException {
        // Copying can take a while and finished recordings do not change, so the readings go on meanwhile.
        if (s.equals("usb all")) return usb(recordings(DIR));
        if (s.matches("usb (help|drive)-[0-9]{10,}")) return usb(java.util.Collections.singletonList(s.substring(4)));
        synchronized (help) {
            if (s.matches("start [0-5]")) {
                if (recorder != null && !auto) return "ok";
                if (recorder != null) stop("the owner started another recording");
                if (DIR.getUsableSpace() < 20 << 20) return "The head unit's storage is almost full. Clear old recordings first.";
                long wall = System.currentTimeMillis();
                new File(DIR, REC).delete();
                auto = false;
                recorder = new Recorder(s.charAt(6) - '0', wall, SystemClock.elapsedRealtime());
                save();
                write(NOW, wall + "|" + s.charAt(6) + "|0\n");
            } else if (s.equals("mark") && recorder != null && !auto) {
                int n = recorder.mark(SystemClock.elapsedRealtime());
                save();
                String[] k = lines(new File(DIR, NOW)).get(0).split("\\|");
                write(NOW, k[0] + "|" + k[1] + "|" + n + "\n");
            } else if (s.equals("mark") && recorder != null) recorder.mark(SystemClock.elapsedRealtime());
            else if (s.equals("stop") && recorder != null && !auto) stop("the owner stopped it");
            else if (s.equals("auto on")) new File(DIR, "no-logs").delete();
            else if (s.equals("auto off")) { write("no-logs", ""); if (recorder != null && auto) stop("the owner turned automatic logs off"); }
            else if (s.equals("clear")) for (String n : recordings(DIR)) drop(n);
        }
        return "ok";
    }

    /** A new recording for a drive that just began. Called under the help lock. */
    private static void startAuto(long now) throws IOException {
        if (recorder != null || new File(DIR, "no-logs").exists() || DIR.getUsableSpace() < 50 << 20) return;
        new File(DIR, REC).delete();
        auto = true;
        recorder = new Recorder(Recorder.AUTO, System.currentTimeMillis(), now);
    }

    /** Where a USB drive is mounted, from the text of /proc/mounts, or null. */
    static String usbMount(List<String> mounts) {
        for (String m : mounts) {
            String[] p = m.split(" ");
            if (p.length > 3 && p[0].startsWith("/dev/") && p[1].matches("/(storage|mnt|mnt/media_rw)/(usb|udisk|sd[a-z])[^/]*(/[^/]+)?") && p[2].matches("vfat|exfat|texfat|tfat|ntfs|tntfs|ufsd|fuseblk") && p[3].matches("(.*,)?rw(,.*)?"))
                return p[1].replace("\\040", " ");
        }
        return null;
    }

    /** Copies to a folder on the USB drive. What is already there is skipped, so it can be used every week. */
    private static synchronized String usb(List<String> names) throws IOException {
        String to = usbMount(lines(new File("/proc/mounts")));
        if (to == null) return "No USB drive found that can be written to. Plug one in, wait a few seconds and try again.";
        File dir = new File(to, "G70 Garage");
        if (!dir.isDirectory() && !dir.mkdir()) return "The USB drive does not accept new files. Is it full or write protected?";
        int copied = 0;
        for (String name : names) {
            String day = name.substring(0, name.indexOf('-') + 1) + new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(new Date(Recorder.time(name)));
            boolean fresh = false;
            for (String end : new String[] {".txt", ".csv"}) {
                File from = new File(DIR, name + end), f = new File(dir, day + end);
                if (f.length() == from.length() && f.exists()) continue;
                fresh = true;
                FileOutputStream o = new FileOutputStream(f);
                try {
                    java.io.InputStream in = new FileInputStream(from);
                    try { byte[] b = new byte[16384]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); } finally { in.close(); }
                    o.getFD().sync();
                } finally { o.close(); }
            }
            if (fresh) copied++;
        }
        return copied == 0 ? "Already on the USB drive, in the folder G70 Garage." : (copied == 1 ? "1 log" : copied + " logs") + " saved on the USB drive, in the folder G70 Garage.";
    }

    private static String command(String s) throws IOException {
        if (s.startsWith("help ")) return help(s.substring(5));
        if (s.equals("quiet on")) write("quiet", "");
        else if (s.equals("quiet off")) new File(DIR, "quiet").delete();
        else if (s.equals("adapter off")) write("no-adapter", "");
        else if (s.matches("adapter use ([0-9A-F]{2}:){5}[0-9A-F]{2}")) { write(Elm.FILE, s.substring(12) + "\n"); new File(DIR, "no-adapter").delete(); if (elm != null) elm.changed(); }
        else if (s.equals("adapter forget")) { new File(DIR, Elm.FILE).delete(); if (elm != null) elm.changed(); }
        else if (s.matches("weight -?50")) { weight = heavy(weight + Integer.parseInt(s.substring(7))); write("weight.txt", weight + "\n"); }
        else if (s.matches("look (metric|imperial) [012]")) write("look.txt", s.substring(5) + "\n");
        else if (s.equals("adapter on")) new File(DIR, "no-adapter").delete();
        else synchronized (care) { if (care.command(s, odo, today())) write("care.txt", care.text()); }
        return "ok";
    }

    /** One connection: "watch" gets readings until it hangs up; anything else is a single command. */
    private static void serve(LocalSocket s) {
        boolean watching = false;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"), 256);
            String c = r.readLine();
            OutputStream o = s.getOutputStream();
            if ("watch".equals(c)) {
                watching = true;
                clients.incrementAndGet();
                while (true) { o.write((line + "\n").getBytes("UTF-8")); Thread.sleep(100); }
            } else if (c != null && c.length() < 60) {
                String x;
                try { x = command(c); } catch (IOException e) { x = "That did not work: " + e.getMessage(); }
                o.write((x.replace('\n', ' ') + "\n").getBytes("UTF-8"));
            }
        } catch (IOException e) { /* the app went away */
        } catch (InterruptedException e) { /* stopping */
        } finally {
            if (watching) clients.decrementAndGet();
            try { s.close(); } catch (IOException e) { /* already closed */ }
        }
    }

    /** New codes compared with the check before. Null when there is nothing to say. */
    static Rules.Alert newCodes(List<Scan> scans, Dtc dtc) {
        if (scans.isEmpty()) return null;
        Set<String> old = new HashSet<>();
        if (scans.size() > 1) for (Scan.Unit u : scans.get(1).units.values()) for (Scan.Code c : u.codes) old.add(u.name + c.code);
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Scan.Unit u : scans.get(0).units.values()) for (Scan.Code c : u.codes)
            if (!old.contains(u.name + c.code) && n++ < 2) b.append(b.length() == 0 ? "" : "  ").append(c.code).append(" (").append(u.name).append("): ").append(dtc.meaning(c.code));
        return n == 0 ? null : new Rules.Alert(Rules.WARN, (n == 1 ? "New trouble code " : n + " new trouble codes. ") + b);
    }

    public static void main(final String[] a) {
        android.os.Looper.prepareMainLooper();      // Android's Bluetooth classes need one
        new Thread("feed") { @Override public void run() {
            try { Feed.run(a); } catch (Throwable e) { System.out.println("stopped: " + e); }
            System.exit(1);                 // feed.sh starts it again
        } }.start();
        android.os.Looper.loop();
    }

    private static void run(String[] a) throws Exception {
        final boolean sim = a.length > 0 && a[0].startsWith("sim");
        final File apk = new File(System.getenv("CLASSPATH").split(":")[0]);
        final LocalServerSocket server = new LocalServerSocket(SOCKET);     // fails if another copy is running
        // The boot class loader's own service classes are only complete with this on the class path: see feed.sh.
        Turbo turbo = new Turbo();
        Source src = sim ? new Sim(!a[0].equals("simcar")) : new Car(turbo);
        dtc = new Dtc(Feed.class.getClassLoader().getResourceAsStream("assets/codes.txt"));
        care.read(lines(new File(DIR, "care.txt")));
        synchronized (help) { if (new File(DIR, REC).exists()) finish(); }        // the power went while recording
        Thread t = new Thread("accept") { @Override public void run() {
            while (true) try {
                final LocalSocket s = server.accept();
                if (clients.get() >= 4) { s.close(); continue; }
                new Thread("client") { @Override public void run() { serve(s); } }.start();
            } catch (IOException e) { System.out.println("socket: " + e); System.exit(1); }
        } };
        t.setDaemon(true);
        t.start();
        System.out.println("reading the car" + (sim ? " (simulated)" : ""));

        List<String> w = lines(new File(DIR, "weight.txt"));
        try { if (!w.isEmpty()) weight = heavy(Integer.parseInt(w.get(0))); } catch (NumberFormatException e) { /* damaged: keep the usual one */ }
        if (!sim) { elm = new Elm(); elm.start(); }
        watchService(sim);
        Road road = new Road();
        boolean useAdapter = true;
        Rules rules = new Rules();
        Trip trip = new Trip();
        File scan = new File(DIR, "scan.log");
        long helpAt = 0, slowAt = 0, scanSeen = scan.lastModified(), saveAt = 0, stopped = 0;
        boolean driving = false, dayDone = false;
        String began = "";
        // A drive that lost power before it could be filed.
        List<String> left = lines(new File(DIR, "drive.now"));
        if (!left.isEmpty()) { append("trips.log", left.get(0)); new File(DIR, "drive.now").delete(); }
        fileTurbo();

        while (true) {
            long now = SystemClock.elapsedRealtime();
            boolean slow = now >= slowAt;
            if (slow) {
                slowAt = now + 5000;
                if (orphan() || !apk.exists()) { System.out.println("service stopped or app replaced"); System.exit(0); }
            }
            Live l = new Live();
            src.read(l, slow);
            if (slow) useAdapter = !new File(DIR, "no-adapter").exists();
            boolean recording, asked;
            synchronized (help) { recording = recorder != null; asked = recording && !auto; }
            if (elm != null) elm.fill(l, now, useAdapter, clients.get() > 0 || asked, recording);
            l.weight = weight;
            l.roadHp = l.running ? road.step(l.speed, l.brake, weight, now, l.rpm) : Double.NaN;
            if (!Double.isNaN(l.roadHp)) l.roadTorque = Obd.torqueFrom(l.roadHp, road.rpm);
            if (!Double.isNaN(l.odo)) odo = l.odo;
            if (l.running) {
                if (!driving) { driving = true; began = clock(); trip.start(now); turbo.start(now); saveAt = now + 60000; dayDone = false; }
                stopped = 0;
                trip.step(l, now);
                turbo.step(l, now);
                if (now >= saveAt) { saveAt = now + 60000; write("drive.now", trip.line(began) + "\n"); write("turbo.now", turbo.text(began, now)); }
                if (!dayDone && l.battery >= 0 && !Double.isNaN(odo)) { dayDone = true; daily(l.battery); }
            } else if (driving) {
                if (stopped == 0) stopped = now;
                if (now - stopped > 20000) {
                    driving = false;
                    if (trip.minutes() >= 1) { append("trips.log", trip.line(began)); write("turbo.now", turbo.text(began, now)); fileTurbo(); }
                    new File(DIR, "drive.now").delete();
                }
            }
            line = l.line();
            synchronized (help) {
                if (driving && l.running && recorder == null) try { startAuto(now); } catch (IOException e) { System.out.println("recording: " + e); }
                if (recorder != null) try {
                    recorder.step(l, now);
                    String why = recorder.over(now);
                    if (why == null && auto && !driving) why = "the engine was switched off";
                    if (why != null) stop(why);
                    else if (now >= helpAt) { helpAt = now + (auto ? 15000 : 5000); save(); }
                } catch (IOException e) { System.out.println("recording: " + e); }
            }
            for (Rules.Alert x : rules.step(l, now)) warn(x);
            long m = scan.lastModified();
            if (slow && m != scanSeen && System.currentTimeMillis() - m > 10000) {      // the check has finished
                scanSeen = m;
                Rules.Alert x = newCodes(Scan.parse(lines(scan)), dtc);
                if (x != null) warn(x);
            }
            Thread.sleep(clients.get() > 0 || l.running && l.pedal > 40 ? 100 : asked ? 200 : recording ? 500 : 1000);      // hard acceleration is timed even when nobody looks
        }
    }

    /** Looks at the car's own oil record now and then. The head unit's provider needs a while after a cold start. */
    private static void watchService(final boolean sim) {
        Thread t = new Thread("service") { @Override public void run() {
            while (true) try {
                Thread.sleep(sim ? 2000 : 45000);
                Service s = sim ? Service.parse("Row: 0 mtn_imat_base=43000, mtn_imat_limit=53000, mtn_imat_unit=1, mtn_mtit_base=20260901, mtn_mtit_limit=20270901") : Service.ask();
                if (s == null) continue;
                List<String> l = lines(new File(DIR, Service.FILE));
                synchronized (care) {
                    if (care.fromCar(s, l.isEmpty() ? "" : l.get(0))) {
                        write("care.txt", care.text());
                        write(Service.FILE, s.key() + "\n");
                        System.out.println("oil change taken from the car's own record");
                    }
                }
                Thread.sleep(1800000);
            } catch (IOException e) { System.out.println("service record: " + e);
            } catch (InterruptedException e) { return; }
        } };
        t.setDaemon(true);
        t.start();
    }

    /** Once per engine start: maintenance that is due, and a battery that is much weaker than a week ago. */
    private static void daily(int battery) throws IOException {
        int day = today();
        List<String> l = lines(new File(DIR, "battery.log"));
        String last = l.isEmpty() ? "" : l.get(l.size() - 1);
        if (last.startsWith(day + " ")) return;
        append("battery.log", day + " " + battery);
        int high = -1;
        for (String s : l) {
            String[] p = s.split(" ");
            try { if (p.length == 2 && day - Integer.parseInt(p[0]) <= 7) high = Math.max(high, Integer.parseInt(p[1])); } catch (NumberFormatException e) { /* damaged line */ }
        }
        if (high - battery >= 20) warn(new Rules.Alert(Rules.WARN, "The 12V battery is at " + battery + "%, down from " + high + "% within a week. Have it tested if this continues."));
        StringBuilder b = new StringBuilder();
        synchronized (care) { for (Care.Item i : care.items) if (i.due(odo, day)) b.append(b.length() == 0 ? "" : ", ").append(i.name); }
        if (b.length() > 0) warn(new Rules.Alert(Rules.WARN, "Maintenance due: " + b));
    }

    /** True when the service script that started this is gone, so an update never leaves an old copy running. */
    private static boolean orphan() throws IOException {
        for (String s : lines(new File("/proc/self/status"))) if (s.startsWith("PPid:")) return s.substring(5).trim().equals("1");
        return false;
    }
}
