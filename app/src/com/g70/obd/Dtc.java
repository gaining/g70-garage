package com.g70.obd;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** Plain-language meaning of a code and where to start looking. Generic definitions;
 * the advice is written for the G70, mainly the 3.3T, from Genesis's public schedule and recall papers. */
final class Dtc {
    private final Map<String, String> names = new HashMap<>();

    Dtc(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        for (String l; (l = r.readLine()) != null; ) if (l.length() > 6) names.put(l.substring(0, 5), l.substring(6));
        r.close();
    }

    /** SAE reserves these for the car maker, so the same number means different things on different cars. */
    static boolean makerSpecific(String c) {
        char k = c.charAt(1);
        if (c.charAt(0) == 'P') return k == '1' || k == '3' && c.charAt(2) < '4';
        return k == '1' || k == '2';
    }

    String meaning(String code) {
        String c = code.substring(0, 5), n = names.get(c);
        if (n != null) return n;
        String area = c.charAt(0) == 'P' ? "Engine or transmission" : c.charAt(0) == 'C' ? "Brakes, steering or suspension"
                : c.charAt(0) == 'B' ? "Body, comfort or airbags" : "Communication between control units";
        return area + (makerSpecific(c) ? " (Genesis-specific code: look it up for the G70)" : " (not in this app's list: look it up by number)");
    }

    private static final String OIL_PIPE = " On the 3.3T, 2019 to 2022, also look for oil around the left turbo: its oil pipe was recalled for leaks.";

    /** NHTSA 24V-191 and Transport Canada 2024-158: 3.3T only, built 2018-05-02 to 2021-09-01, and it replaces an earlier repair. */
    static final String RECALL = "The left turbo's oil feed pipe can leak oil onto hot parts, which is a fire risk. It covers cars built up to September 1, 2021, also if the pipe was already replaced in the older 2019 recall. "
            + "Ask a Genesis dealer to check your VIN: the repair is free. If you smell burning oil or see smoke, stop and switch off.";

    /** Where to start, or null. Likely causes only: a code names a symptom, not a part. */
    static String hint(String code) {
        String c = code.substring(0, 5);
        if (c.charAt(0) == 'U') return "Check battery voltage first: a weak battery sets many of these at once. Then connectors and wiring.";
        if (c.charAt(0) != 'P' || makerSpecific(c)) return null;
        int n;
        try { n = Integer.parseInt(c.substring(1)); } catch (NumberFormatException e) { return null; }
        if (n == 524 || n == 217) return "STOP the engine as soon as it is safe. Check oil or coolant level before starting it again." + (n == 524 ? OIL_PIPE : "");
        if (n >= 300 && n <= 306) return "If the engine light flashes, ease off and stop driving soon: misfires can ruin the catalyst. "
                + (n == 300 ? "" : "Cylinder " + (n - 300) + " is in bank " + (n % 2 == 1 ? "1 (cylinders 1, 3, 5)" : "2 (cylinders 2, 4, 6)") + " of the 3.3T's V6. ")
                + "Start with the spark plugs: Genesis replaces the 3.3T's every 70,000 km (42,000 mi), and a wrong gap or type also does this. "
                + (n == 300 ? "Several cylinders at once point to something shared, such as fuel pressure or an air leak." : "Then swap this coil with one from another cylinder: if the code moves, it is the coil. After that, the injector.");
        if (n == 171 || n == 174 || n == 2187 || n == 2189) return "The 3.3T has no air flow sensor to blame: it goes by pressure. Look for air leaks: intercooler hoses and clamps, charge pipes, vacuum hoses. "
                + "Codes on both banks point to something shared, like a leak or low fuel pressure. One bank points to that side.";
        if (n == 172 || n == 175 || n == 2188 || n == 2190) return "Check the air filter first, then for a stuck purge valve, a leaking injector or high fuel pressure. Codes on both banks point to something shared, one bank to that side.";
        if (n == 299 || n == 2263) return "Check the charge pipes, clamps and intercooler hoses for a leak first. Genesis wants those hoses inspected every 32,000 km on the 3.3T. Then the wastegates and bypass valves: the 3.3T has two turbos.";
        if (n == 234 || n >= 243 && n <= 246) return "Go easy on the throttle. Check the wastegate, its wiring, and any tuning box or boost changes.";
        if (n == 457 || n == 455 || n == 442 || n == 456) return "Tighten or replace the fuel cap first. It can take several drives to clear. If it returns, have the system smoke-tested.";
        if (n >= 440 && n <= 453 || n == 496) return "Check the purge valve, its hoses and connector.";
        if (n == 420 || n == 430) return "Fix misfires, exhaust leaks and mixture codes first. Then test the rear oxygen sensor before replacing a catalyst. Aftermarket downpipes also cause this.";
        if (n == 88) return "On the 2.0T this has a recall (24V-528, 2019 to 2023): the high pressure fuel pump, free at a dealer. The recall does not cover the 3.3T: there, check the pressure sensor, its wiring and the pump.";
        if (n >= 87 && n <= 90 || n >= 190 && n <= 193) return "Check the fuel pumps, pressure sensor and wiring. Stop driving if the engine cuts out or you smell fuel.";
        if (n >= 10 && n <= 25) return "Check engine oil level and condition first, then the cam timing oil valve and its connector. Low oil can come from a leak." + OIL_PIPE;
        if (n == 128 || n == 125) return "Often a thermostat stuck open. Check the coolant level with the engine cold.";
        if (n >= 30 && n <= 58 || n >= 130 && n <= 161 || n >= 2195 && n <= 2198 || n >= 2270 && n <= 2273) return "Check the sensor's connector and wiring and for exhaust leaks before replacing the sensor. Bank 1 and 2 are the two sides of the V6; sensor 1 is before the catalyst.";
        if (n >= 100 && n <= 113 || n == 68) return "Check the air filter, intake pipe and the sensor's connector.";
        if (n >= 121 && n <= 123 || n >= 221 && n <= 223 || n >= 2101 && n <= 2138) return "Power may be limited. Check the throttle body and pedal connectors, and battery voltage.";
        if (n >= 520 && n <= 523) return "Check the oil level now. If it is fine, have the real oil pressure measured before blaming the sensor." + OIL_PIPE;
        if (n >= 560 && n <= 563 || n == 625 || n == 626) return "Test the battery and alternator, and clean the battery terminals.";
        if (n >= 351 && n <= 356) return "Check the coil's connector, then swap it with another cylinder and see if the code moves.";
        if (n >= 700 && n <= 882) return "Look for codes from the transmission too. Check for leaks. Drive gently, and stop if it slips or bangs into gear. Genesis sets no change interval for this fluid, so on a high mileage car ask about its condition.";
        return "Check the part's connector and wiring first. If the code stays after a few drives, have it looked at.";
    }
}
