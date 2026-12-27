package com.g70.obd;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adds mph and Fahrenheit after the km/h and Celsius in a text. No Android, so it can be tested on a PC. */
final class Units {
    static final double MPH = 0.621371;
    // Not the end of a range: "0-100 km/h" is the name of a test.
    private static final Pattern SPEED = Pattern.compile("(?<![\\d.-])(\\d+) km/h"), TEMP = Pattern.compile("(?<![\\d.-])(-?\\d+) °C");

    static double fahrenheit(double c) { return c * 1.8 + 32; }

    static String add(String s, boolean mph, boolean f) {
        if (mph) s = each(s, SPEED, true);
        return f ? each(s, TEMP, false) : s;
    }

    private static String each(String s, Pattern p, boolean speed) {
        Matcher m = p.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            double v = Double.parseDouble(m.group(1));
            m.appendReplacement(b, m.group() + " (" + (speed ? Math.round(v * MPH) + " mph" : Math.round(fahrenheit(v)) + " °F") + ")");
        }
        return m.appendTail(b).toString();
    }
}
