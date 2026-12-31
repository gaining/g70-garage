package com.g70.obd;

import java.util.*;

public class LiveTest {
    static int n, bad;
    static void is(String what, Object got, Object want) { n++; if (!String.valueOf(got).equals(String.valueOf(want))) { bad++; System.out.println("FAIL " + what + ": got " + got + ", want " + want); } }
    static Live warm() { Live l = new Live(); l.running = true; l.rpm = 632; l.speed = 0; l.pedal = 0; l.brake = 0; l.coolant = 95; l.oil = 90; l.battery = 62; l.odo = 48210.4; l.fuelLow = l.washer = l.brakeFluid = 0; Arrays.fill(l.tires, 0); return l; }
    interface Set { void on(Live l, int i); }
    /** Runs the rules once a second and joins the warnings' first two words. */
    static String run(Rules r, int from, int secs, Set s) { StringBuilder b = new StringBuilder(); for (int i = 0; i < secs; i++) { Live l = warm(); s.on(l, i); for (Rules.Alert a : r.step(l, (from + i) * 1000L)) b.append(a.level).append(a.text.split(" ")[0]).append(i).append(' '); } return b.toString().trim(); }

    public static void main(String[] x) {
        is("coolant byte from the car", Live.temp(0xb5), 87.75); is("oil byte", Live.temp((byte) 0x9e), 70.5); is("no reading", Live.temp(0xff), Double.NaN); is("nothing yet", Live.temp(0), Double.NaN);
        is("no outside reading", Live.outside(0, 0), Double.NaN); is("freezing", Live.outside(0, 32), 0.0); is("cold day", Live.outside(-12, 10), -12.0);
        Live l = warm(); l.outside = -4; l.windows[1] = 1; l.best = 5.4; l.tires[2] = 1; is("round trip", Live.parse(l.line()).line(), l.line()); is("empty round trip", Live.parse(new Live().line()).line(), new Live().line());
        is("cut line", Live.parse(l.line().substring(0, 30)), null); is("rubbish", Live.parse(l.line().replace("632", "abc")), null); is("null", Live.parse(null), null);

        is("steady idle is quiet", run(new Rules(), 0, 600, (a, i) -> a.rpm = 632 + (i % 7) * 3 - 9), "");
        is("idle like the car's own", run(new Rules(), 0, 120, (a, i) -> a.rpm = 625 + (i * 5) % 19), "");
        is("rough idle", run(new Rules(), 0, 120, (a, i) -> a.rpm = i % 2 == 0 ? 520 : 760).startsWith("1The"), true);
        is("letting go of the pedal is not rough", run(new Rules(), 0, 60, (a, i) -> { int c = i % 20; a.pedal = c < 5 ? 10 : 0; a.rpm = c < 5 ? 2500 : c < 8 ? 1500 : 632; }), "");
        is("driving is not rough idle", run(new Rules(), 0, 120, (a, i) -> { a.speed = 50; a.rpm = 1500 + i % 2 * 900; }), "");
        is("overheat warns, then says stop", run(new Rules(), 0, 260, (a, i) -> a.coolant = 100 + i * 0.1).replaceAll("[0-9]+( |$)", " ").trim(), "1Coolant 2Engine");
        is("fast climb", run(new Rules(), 0, 40, (a, i) -> a.coolant = 98 + i * 0.35).contains("1Coolant"), true);
        is("normal warm-up is quiet", run(new Rules(), 0, 900, (a, i) -> { a.coolant = Math.min(100, 20 + i * 0.3); a.oil = Math.min(95, 20 + i * 0.15); }), "");
        is("hot oil once", run(new Rules(), 0, 60, (a, i) -> a.oil = 132), "1Engine5");
        is("very hot oil", run(new Rules(), 0, 10, (a, i) -> a.oil = 141), "2Engine2");
        is("cold oil, hard use, once", run(new Rules(), 0, 30, (a, i) -> { a.oil = 40; a.rpm = 4000; a.speed = 60; a.pedal = 40; }), "1Oil1");
        is("cold oil, gentle", run(new Rules(), 0, 30, (a, i) -> { a.oil = 40; a.rpm = 2500; a.pedal = 9; }), "");
        is("unknown readings are quiet", run(new Rules(), 0, 60, (a, i) -> { a.oil = a.coolant = a.speed = a.pedal = Double.NaN; a.battery = a.washer = a.fuelLow = a.brakeFluid = -1; Arrays.fill(a.tires, 255); }), "");
        is("one bad sample is ignored", run(new Rules(), 0, 30, (a, i) -> { if (i == 9) { a.coolant = 121; a.brakeFluid = 1; } }).contains("2"), false);
        is("weak battery after a minute", run(new Rules(), 0, 90, (a, i) -> a.battery = 45), "112V60");
        is("brake fluid", run(new Rules(), 0, 9, (a, i) -> a.brakeFluid = 1), "2The3"); is("tire", run(new Rules(), 0, 9, (a, i) -> a.tires[2] = 1), "1The3"); is("invalid flag", run(new Rules(), 0, 9, (a, i) -> a.brakeFluid = 3), "");
        Rules r = new Rules(); run(r, 0, 20, (a, i) -> a.oil = 132); run(r, 20, 5, (a, i) -> a.oil = 110); is("again after cooling", run(r, 25, 20, (a, i) -> a.oil = 132), "1Engine5");
        is("engine off is quiet", run(new Rules(), 0, 30, (a, i) -> { a.running = false; a.coolant = 125; }), "");

        Care c = new Care(); int day = 20000; double odo = 48210.4;
        is("nothing due at first", c.find("oil").due(odo, day), false); is("done", c.command("done oil", odo, day), true); is("left", c.find("oil").kmLeft(odo), 10000);
        c.command("last oil -1000", odo, day); is("moved back", c.find("oil").lastKm, 47210); c.command("last oil 10000", odo, day); is("never past today", c.find("oil").lastKm, 48210);
        is("due by distance", c.find("oil").due(odo + 10000, day), true); is("due by time", c.find("oil").due(odo, day + 365), true); is("not yet", c.find("oil").due(odo + 9000, day + 300), false);
        is("levels need no odometer", c.command("done levels", Double.NaN, day), true); is("levels due", c.find("levels").due(Double.NaN, day + 30), true);
        is("no odometer", c.command("done tires", Double.NaN, day), false); is("unknown item", c.command("done x", odo, day), false); is("silly step", c.command("every oil 999999", odo, day), false); is("junk", c.command("", odo, day), false);
        Care d = new Care(); d.read(Arrays.asList(c.text().split("\n"))); is("saved and read", d.text(), c.text()); d.read(Arrays.asList("oil x 1 2 3", "", "zz 1 2 3 4")); is("damaged lines", d.text(), c.text());

        is("normal swings are quiet", run(new Rules(), 0, 600, (x1, i) -> x1.coolant = 97.5 + 9.5 * Math.sin(i / 12.0)), "");
        String row = "Row: 0 mtn_imat_base=43000, mtn_imat_limit=53000, mtn_imat_unit=1, mtn_mtit_base=20260901, mtn_mtit_limit=20270901"; Service s1 = Service.parse(row);
        is("record", s1.key(), "43000 53000 " + java.time.LocalDate.of(2026, 9, 1).toEpochDay() + " " + java.time.LocalDate.of(2027, 9, 1).toEpochDay()); is("with a time", Service.parse(row.replace("20260901", "20260901123000")).key(), s1.key());
        for (String z : new String[] {"", "No result found.", row.replace("unit=1", "unit=2"), row.replace("53000", "43000"), row.replace("20260901", "NULL"), row.replace("20260901", "20261301"), row.replace("43000", "0"), row.replace("20270901", "0")}) is("not usable: " + z, Service.parse(z), null);
        Care o = new Care(); is("taken over", o.fromCar(s1, ""), true); is("left by the car's record", o.find("oil").kmLeft(odo) + " " + o.find("oil").everyDays, "4790 365"); is("known as the car's", o.isFromCar(s1.key()), true); is("only once", o.fromCar(s1, s1.key()), false);
        o.command("done oil", odo, day); is("own entry", o.isFromCar(s1.key()), false); is("own entry stays", o.fromCar(s1, "") + " " + o.find("oil").lastKm, "false 48210");
        is("the next change is taken", o.fromCar(Service.parse(row.replace("43000", "52900").replace("53000", "62900")), s1.key()) + " " + o.find("oil").lastKm, "true 52900"); is("nothing read", o.fromCar(null, ""), false);

        Trip t = new Trip(); t.start(0); Live q = null;
        for (int i = 0; i <= 200; i++) { q = warm(); double s = i / 10.0; q.speed = s < 5 ? 0 : (s - 5) * 20; q.odo = 100 + s / 100; t.step(q, i * 100); }
        is("0-100 in five seconds", Math.abs(q.best - 5) < 0.11, true); is("top speed", q.maxSpeed, 300.0); is("line", t.line("w"), "w|0|0.2|300|632|95|90|" + String.format(Locale.US, "%.1f", q.best) + "|-|-|" + String.format(Locale.US, "%.1f", q.best60));
        t.start(0); for (int i = 0; i <= 200; i++) { q = warm(); double s = i / 10.0; q.speed = s < 5 ? 0 : s < 8 ? (s - 5) * 20 : s < 10 ? 60 - (s - 8) * 25 * 4 : (s - 10) * 15 + 10; if (q.speed < 1 && s >= 8) q.speed = 5; t.step(q, i * 100); }
        is("braking cancels the timer", q.best, Double.NaN);
        t.start(0); for (int i = 0; i <= 20; i++) { q = warm(); q.speed = i * 10; t.step(q, i * 2000); } is("too few readings: no time", q.best, Double.NaN);
        // Answers recorded from the car on 2026-12-25.
        int[] f = Obd.answer("7E81008410B200C0A00\r7E8216284AAAAAAAAAA\r\r", "010B0C62");
        is("boost sensor", Obd.raw(f, 0x0B), 32); is("engine speed", Obd.raw(f, 0x0C) / 4.0, 640.0); is("actual torque", Obd.percent(Obd.raw(f, 0x62)), 7.0); is("not in it", Obd.raw(f, 0x33), -1);
        is("with spaces", Obd.raw(Obd.answer("7E8 03 41 33 62\r\r", "0133"), 0x33), 98);
        String mixed = "7E8101462F1904B4D54\r7E807590 2FF03020064\r7E803410B21\r";
        is("the head unit's own traffic is skipped", Obd.raw(Obd.answer(mixed, "010B"), 0x0B), 33);
        is("frames mixed up", Obd.answer("7E810084 10B200C0A00\r7E8226284AAAAAAAAAA", "010B0C62"), null); is("cut short", Obd.answer("7E81008410B200C0A00", "010B0C62"), null);
        for (String j : new String[] {"", "NO DATA", "SEARCHING...\rUNABLE TO CONNECT", "BUFFER FULL", "7E8", "7E80", "?", "7E80G410B21"}) is("junk: " + j, Obd.answer(j, "010B"), null);
        String c2 = "7E8101346A30C240000\r7E8210000FFFFA30B24\r7E822012B0000FFFFAA\r";
        is("misfires now, not the average", Obd.misfires(Obd.answer(c2, "06A3")), 0); is("misfires counted", Obd.misfires(Obd.answer(c2.replace("240000\r7E821", "24000E\r7E821"), "06A3")), 14);
        is("trim", Obd.trim(0x83), 2.34375); is("no trim", Obd.trim(-1), Double.NaN); is("catalyst", Math.round(Obd.catalyst(0x14b1)), 490L);
        is("idle torque", Obd.torque(8, 7, 630), 6.3); is("factory power", Math.round(Obd.wheelHp(433, 6000)), 310L); is("coasting", Obd.wheelHp(-20, 3000), 0.0); is("unknown friction", Obd.wheelHp(Obd.torque(8, Double.NaN, 630), 640), Double.NaN);
        l = warm(); l.boost = -9.4; l.hp = 4; l.trim2 = 2.3; l.adapter = 3; l.misfires[1] = 299; is("adapter round trip", Live.parse(l.line()).line(), l.line()); is("cylinder 2", Live.parse(l.line()).misfires[1], 299);
        is("no adapter is quiet", run(new Rules(), 0, 60, (q1, i) -> { }), ""); is("old count is quiet", run(new Rules(), 0, 60, (q1, i) -> q1.misfires[1] = 299), "");
        is("misfiring, once", run(new Rules(), 0, 60, (q1, i) -> q1.misfires[1] = i), "1Cylinder10"); is("count starts over", run(new Rules(), 0, 60, (q1, i) -> q1.misfires[1] = i < 5 ? 299 : 3), "");
        is("lean", run(new Rules(), 0, 90, (q1, i) -> q1.trim1 = 24), "1Fuel30"); is("lean but cold", run(new Rules(), 0, 90, (q1, i) -> { q1.trim1 = 24; q1.coolant = 40; }), ""); is("the car's own trims", run(new Rules(), 0, 90, (q1, i) -> { q1.trim1 = 2.3; q1.trim2 = 0.8; }), "");
        is("hot catalyst", run(new Rules(), 0, 30, (q1, i) -> q1.catalyst = 930), "1The8");
        t.start(0); q = warm(); q.topBoost = 14.2; q.topHp = 288; t.step(q, 0); q = warm(); t.step(q, 100); is("peaks kept", q.maxBoost + " " + q.maxHp, "14.2 288.0"); is("in the drive line", t.line("w").endsWith("|14.2|288|-"), true);
        // Wheel horsepower from the speed alone, given in whole km/h ten times a second like a car would.
        for (double acc : new double[] {1.5, 3, 5}) for (int kg : new int[] {1600, 1900}) {
            Road rd = new Road(); double worst = 0, wobble = 0; int count = 0;
            for (int i = 0; i < 80; i++) { double v = 8 + acc * i / 10, got = rd.step(Math.floor(v * 3.6), 0, kg, i * 100), want = Road.hp(v - acc * 0.75, acc, kg); if (i < 16 || Double.isNaN(got)) continue; count++; worst = Math.max(worst, Math.abs(got - want) / want); }
            is("road hp " + acc + " " + kg + " off by " + Math.round(worst * 100) + "%", worst < 0.13 && count > 60, true);
        }
        is("300 hp check by hand", Math.round(Road.hp(27.78, 3.7, 1900)), 295L);
        Road rd = new Road(); double top = 0; for (int i = 0; i < 100; i++) { double g = rd.step(100, 0, 1900, i * 100); if (!Double.isNaN(g)) top = Math.max(top, g); } is("steady speed", top, 0.0);
        rd = new Road(); for (int i = 0; i < 40; i++) top = rd.step(20 + i, i > 30 ? 9 : 0, 1900, i * 100); is("braking", top, Double.NaN);
        rd = new Road(); for (int i = 0; i < 40; i++) top = rd.step(20 + i * 4, 0, 1900, i * 1000); is("once a second is too slow", top, Double.NaN);
        l = warm(); l.roadHp = 210; l.maxRoadHp = 250; is("without an adapter", l.power() + " " + l.maxPower(), "210.0 250.0"); l.hp = 280; l.maxHp = 300; is("with one", l.power() + " " + l.maxPower(), "280.0 300.0");
        l.weight = 1650; is("weight round trip", Live.parse(l.line()).weight, 1650);
        for (int g = 1; g <= 8; g++) for (int v = 12; v <= 180; v += 7) if (Gear.rpm(g, v) >= 700) for (double e : new double[] {0.97, 1, 1.03}) if (Gear.of(Gear.rpm(g, v) * e, v) != g) is("gear " + g + " at " + v + " x" + e, Gear.of(Gear.rpm(g, v) * e, v), g);
        is("no gear", Gear.of(650, 0) + " " + Gear.of(2500, 5) + " " + Gear.of(Double.NaN, 50) + " " + Gear.of(2000, Double.NaN) + " " + Gear.of(3500, 60), "0 0 0 0 0");
        l = warm(); l.torque = 460; l.maxTorque = 480; l.roadTorque = 400; l.maxRoadTorque = 410; is("torque without an adapter", l.nm() + " " + l.maxNm(), "400.0 410.0"); l.hp = 200; Live tq = Live.parse(l.line()); is("torque with one", tq.nm() + " " + tq.maxNm() + " " + tq.maxRoadTorque, "460.0 480.0 410.0");
        is("torque from the wheels", Math.round(Obd.torqueFrom(Obd.wheelHp(450, 4000), 4000)) + " " + Obd.torqueFrom(5, 700), "450 NaN");
        rd = new Road(); double rt = 0; for (int ms = 0; ms <= 4000; ms += 100) rt = rd.step(60 + ms * 0.01, 0, 1900, ms, ms < 3000 ? 5000 : 4000); is("average revs across a shift", rd.rpm > 4300 && rd.rpm < 4700 && rt > 50, true);
        is("crank", Math.round(Obd.crankHp(Obd.wheelHp(500, 5000))), Math.round(500 * 5000 / 7120.9));
        Gear box = new Gear(); String gears = ""; for (int ms = 0; ms <= 3000; ms += 100) { int g = box.step(ms < 1500 ? Gear.rpm(3, 60) : ms < 2000 ? 2500 : Gear.rpm(4, 60), 60, ms); if (!gears.endsWith("" + g)) gears += g; } is("a shift", gears, "03" + "04");
        is("imperial", Units.imperial("Top 118 km/h,  3 RPM  oil 88 °C, -9 °C"), "Top 73 mph,  3 RPM  oil 190 °F, 16 °F");
        is("name of a test", Units.imperial("0-100 km/h"), "0-100 km/h"); is("no reading, units", Units.imperial("-- °C, - km/h"), "-- °C, - km/h");
        is("distance", Units.imperial("Last at 12,000 km, 18.4 km, about 238 km left, 0 km"), "Last at 7,456 mi, 11.4 mi, about 148 mi left, 0 mi"); is("weight", Units.imperial("at 1,900 kg with"), "at 4,189 lb with");
        is("sentence", Units.imperial("Coolant is hot: 113 °C. Ease off."), "Coolant is hot: 235 °F. Ease off."); is("other text", Units.imperial("Fuel 48%, 14.2 psi, 3 kmx"), "Fuel 48%, 14.2 psi, 3 kmx");
        t = new Trip(); t.start(0); q = warm(); for (int k = 0; k <= 50; k++) { q = warm(); q.speed = k * 2.5; t.step(q, k * 125); }
        is("0-60 before 0-100", Math.abs(q.best60 - 4.83) < 0.02 && Math.abs(q.best - 5) < 0.02, true); is("0-60 in the drive line", t.line("w").endsWith("|4.8"), true);
        t.start(0); for (int k = 0; k <= 39; k++) { q = warm(); q.speed = k * 2.5; t.step(q, k * 125); } is("only 0-60", !Double.isNaN(q.best60) && Double.isNaN(q.best), true); is("0-60 round trip", Live.parse(q.line()).line(), q.line());
        Care miles = new Care(); is("a thousand miles more", miles.command("every oil 1609", 48000, 9), true); is("7,200 mi", Math.round(miles.find("oil").everyKm * Units.MILE / 100) * 100, 7200L);
        miles.command("done oil", 48000, 9); is("a thousand miles back", miles.command("last oil -1609", 48000, 9), true); is("last at", miles.find("oil").lastKm, 46391);
        System.out.println(n - bad + "/" + n + " passed"); if (bad > 0) System.exit(1);
    }
}
