package com.g70.obd;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The last oil change as the car itself keeps it for its Maintenance page. Only read, never written, and only these five
 * columns are asked for: the same table can also hold personal details.
 */
final class Service {
    static final String FILE = "oil-car.txt";
    private static final String[] ASK = {"/system/bin/content", "query", "--uri", "content://com.hkmc.telematics.service.util.db.VehicleSettingProvider/service_info",
            "--projection", "mtn_imat_base:mtn_imat_limit:mtn_imat_unit:mtn_mtit_base:mtn_mtit_limit"};

    final int km, nextKm, day, nextDay;

    private Service(int km, int nextKm, int day, int nextDay) { this.km = km; this.nextKm = nextKm; this.day = day; this.nextDay = nextDay; }

    String key() { return km + " " + nextKm + " " + day + " " + nextDay; }

    static Service ask() throws IOException {
        Process p = new ProcessBuilder(ASK).redirectErrorStream(true).start();
        p.getOutputStream().close();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
        Service s = null;
        for (String l; (l = r.readLine()) != null; ) if (s == null) s = parse(l);
        r.close();
        return s;
    }

    /** Null unless every value makes sense. Unit 1 is km; what the car writes for miles is not known, so that is left alone. */
    static Service parse(String row) {
        int[] v = new int[5];
        String[] n = {"imat_base", "imat_limit", "imat_unit", "mtit_base", "mtit_limit"};
        for (int i = 0; i < 5; i++) {
            Matcher m = Pattern.compile("mtn_" + n[i] + "=([0-9]{1,8})(?:[0-9]{6})?(?:,|$)").matcher(row.trim());
            if (!m.find()) return null;
            v[i] = Integer.parseInt(m.group(1));
        }
        int day = day(v[3]), next = day(v[4]);
        if (v[2] != 1 || v[0] <= 0 || v[1] - v[0] < 1000 || v[1] - v[0] > 50000 || day < 0 || next - day < 28 || next - day > 1900) return null;
        return new Service(v[0], v[1], day, next);
    }

    /** yyyyMMdd as days since 1970, or -1. */
    static int day(int date) {
        int y = date / 10000, m = date / 100 % 100, d = date % 100;
        if (y < 2015 || y > 2099 || m < 1 || m > 12 || d < 1 || d > 31) return -1;
        java.util.Calendar c = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, m - 1, d);
        return (int) (c.getTimeInMillis() / 86400000L);
    }
}
