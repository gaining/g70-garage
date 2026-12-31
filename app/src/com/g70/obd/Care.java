package com.g70.obd;

import java.util.ArrayList;
import java.util.List;

/** Maintenance reminders, starting from Genesis's normal schedule for the G70 3.3T, by distance and time. Text form, one per line: id lastKm lastDay everyKm everyDays (last -1: never set). */
final class Care {
    static final class Item {
        final String id, name;
        int lastKm = -1, lastDay = -1, everyKm, everyDays;
        Item(String id, String name, int km, int days) { this.id = id; this.name = name; everyKm = km; everyDays = days; }

        boolean set() { return lastDay >= 0; }
        /** Distance left, or a very large number when this item only goes by time. */
        int kmLeft(double odo) { return everyKm == 0 || lastKm < 0 || Double.isNaN(odo) ? Integer.MAX_VALUE : lastKm + everyKm - (int) odo; }
        int daysLeft(int today) { return everyDays == 0 ? Integer.MAX_VALUE : lastDay + everyDays - today; }
        boolean due(double odo, int today) { return set() && (kmLeft(odo) <= 0 || daysLeft(today) <= 0); }
    }

    final List<Item> items = new ArrayList<>();

    Care() {
        items.add(new Item("oil", "Engine oil and filter", 10000, 365));
        items.add(new Item("levels", "Check oil and coolant by hand", 0, 30));
        items.add(new Item("tires", "Rotate tires", 10000, 365));
        items.add(new Item("cabin", "Cabin air filter", 10000, 365));
        items.add(new Item("air", "Engine air filter", 40000, 1461));
        items.add(new Item("hoses", "Check intercooler hoses", 32000, 730));
        items.add(new Item("brake", "Brake fluid", 78000, 1461));
        items.add(new Item("plugs", "Spark plugs", 70000, 2557));
        items.add(new Item("trans", "Transmission fluid (Genesis sets no interval)", 96000, 0));
    }

    Item find(String id) { for (Item i : items) if (i.id.equals(id)) return i; return null; }

    void read(List<String> lines) {
        for (String l : lines) {
            String[] p = l.trim().split(" ");
            Item i = p.length == 5 ? find(p[0]) : null;
            if (i == null) continue;
            try {
                int a = Integer.parseInt(p[1]), b = Integer.parseInt(p[2]), c = Integer.parseInt(p[3]), d = Integer.parseInt(p[4]);
                i.lastKm = a; i.lastDay = b; i.everyKm = c; i.everyDays = d;
            } catch (NumberFormatException e) { /* a damaged line: keep the defaults */ }
        }
    }

    /**
     * Takes over the car's own oil record when it is new. "used" is the record taken over before: once used it is left alone, so
     * a change you enter yourself stays. An older record than your own entry is ignored.
     */
    boolean fromCar(Service s, String used) {
        Item i = find("oil");
        if (s == null || s.key().equals(used) || i.set() && i.lastKm > s.km) return false;
        i.lastKm = s.km; i.lastDay = s.day; i.everyKm = s.nextKm - s.km; i.everyDays = s.nextDay - s.day;
        return true;
    }

    /** True while the oil reminder is exactly what the car says. */
    boolean isFromCar(String used) {
        Item i = find("oil");
        return i.set() && (i.lastKm + " " + (i.lastKm + i.everyKm) + " " + i.lastDay + " " + (i.lastDay + i.everyDays)).equals(used);
    }

    String text() {
        StringBuilder b = new StringBuilder();
        for (Item i : items) b.append(i.id).append(' ').append(i.lastKm).append(' ').append(i.lastDay).append(' ').append(i.everyKm).append(' ').append(i.everyDays).append('\n');
        return b.toString();
    }

    /** "done ID", "last ID +/-km", "every ID +/-km". False when the command makes no sense or changes nothing. */
    boolean command(String s, double odo, int today) {
        String[] p = s.trim().split(" ");
        Item i = p.length < 2 ? null : find(p[1]);
        if (i == null) return false;
        if (p[0].equals("done") && p.length == 2) {
            if (i.everyKm > 0 && Double.isNaN(odo)) return false;
            i.lastKm = Double.isNaN(odo) ? -1 : (int) odo;
            i.lastDay = today;
            return true;
        }
        if (p.length != 3 || i.everyKm == 0) return false;
        int by;
        try { by = Integer.parseInt(p[2]); } catch (NumberFormatException e) { return false; }
        if (Math.abs(by) > 10000) return false;
        if (p[0].equals("last") && i.lastKm >= 0 && !Double.isNaN(odo)) {
            i.lastKm = Math.max(0, Math.min((int) odo, i.lastKm + by));
            return true;
        }
        if (p[0].equals("every")) { i.everyKm = Math.max(1000, Math.min(200000, i.everyKm + by)); return true; }
        return false;
    }
}
