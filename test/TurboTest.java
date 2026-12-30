package com.g70.obd;

/** The turbo message check: nothing heard, some heard, and a long drive. */
public class TurboTest {
    static int n, bad;
    static void is(String what, Object got, Object want) { n++; if (!String.valueOf(got).equals(String.valueOf(want))) { bad++; System.out.println("FAIL " + what + ": got " + got + ", want " + want); } }
    public static void main(String[] a) {
        Turbo t = new Turbo(); Live l = new Live(); l.rpm = 2500; l.speed = 80; l.pedal = 30; l.boost = Double.NaN;
        t.start(1000); t.step(l, 2000);
        is("nothing", t.text("D", 121000), "D, 2 min, top 80 km/h: turbo messages 0, all by number none\n");
        t.heard(6, null); t.step(l, 3000);
        is("only temperatures", t.text("D", 121000), "D, 2 min, top 80 km/h: turbo messages 0, all by number 6=1\n");
        byte[] m = {1, (byte) 0xff, 3}; t.heard(4, m); m[0] = 9; t.step(l, 4000); t.step(l, 6000);
        is("kept once, own copy", t.text("D", 121000), "D, 2 min, top 80 km/h: turbo messages 1, all by number 4=1 6=1\n  3 s, 2500 rpm, 80 km/h, pedal 30, reader boost none: 01ff03\n");
        t.heard(4, null); t.heard(99, null); t.heard(0, null); t.heard(-1, null); t.step(l, 8000);
        is("odd ones", t.text("D", 121000).split("\n").length, 2);
        t.start(0); l.boost = 7.25;
        for (int s = 0; s < 6 * 3600; s++) { t.heard(4, new byte[100]); t.step(l, s * 1000L); }
        String[] x = t.text("D", 21600000).split("\n");
        is("long drive stays small", x.length > 90 && x.length <= 201, true);
        is("first kept", x[1].startsWith("  0 s,"), true);
        is("last is near the end", Integer.parseInt(x[x.length - 1].trim().split(" ")[0]) > 21000, true);
        is("long message cut", x[1].endsWith(new String(new char[64]).replace('\0', '0')), true);
        t.start(0); is("reset", t.text("D", 0), "D, 0 min, top 0 km/h: turbo messages 0, all by number none\n");
        System.out.println((n - bad) + "/" + n + " turbo"); if (bad > 0) System.exit(1);
    }
}
