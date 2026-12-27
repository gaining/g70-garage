package com.g70.obd;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Everything is measured and saved in metric; this turns what is shown into US units. No Android, so it can be tested on a PC. */
final class Units {
    static final double MILE = 0.621371, LBFT = 0.737562, LB = 2.204623;
    // A number that ends a range is left alone: "0-100 km/h" is the name of a test.
    private static final Pattern MEASURE = Pattern.compile("(?<![\\d.,-])(-?[\\d,]*\\d(?:\\.\\d+)?) (km/h|km|kg|°C)(?![\\w/])");

    static double fahrenheit(double c) { return c * 1.8 + 32; }

    static String imperial(String s) {
        Matcher m = MEASURE.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String n = m.group(1), u = m.group(2);
            double v = Double.parseDouble(n.replace(",", ""));
            v = u.equals("°C") ? fahrenheit(v) : v * (u.equals("kg") ? LB : MILE);
            String f = (n.indexOf(',') >= 0 ? "%,." : "%.") + (n.indexOf('.') >= 0 ? 1 : 0) + "f ";
            m.appendReplacement(b, String.format(Locale.US, f, v) + (u.equals("°C") ? "°F" : u.equals("kg") ? "lb" : u.equals("km") ? "mi" : "mph"));
        }
        return m.appendTail(b).toString();
    }
}
