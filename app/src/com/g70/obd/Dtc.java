package com.g70.obd;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** Plain-language meaning of a code and where to start looking. Generic definitions, not Genesis service data. */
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
        return area + (makerSpecific(c) ? " (Genesis-specific code: look it up for a 2022 G70 3.3T)" : " (not in this app's list: look it up by number)");
    }

    /** Where to start, or null. Likely causes only: a code names a symptom, not a part. */
    static String hint(String code) {
        String c = code.substring(0, 5);
        if (c.charAt(0) == 'U') return "Check battery voltage first: a weak battery sets many of these at once. Then connectors and wiring.";
        if (c.charAt(0) != 'P' || makerSpecific(c)) return null;
        int n;
        try { n = Integer.parseInt(c.substring(1)); } catch (NumberFormatException e) { return null; }
        if (n == 524 || n == 217) return "STOP the engine as soon as it is safe. Check oil or coolant level before starting it again.";
        if (n >= 300 && n <= 306) return "If the engine light flashes, ease off and stop driving soon: misfires can ruin the catalyst. Check spark plugs and coils first (swap a coil and see if the code moves), then injectors and air leaks.";
        if (n == 171 || n == 174 || n == 2187 || n == 2189) return "Look for air leaks after the air flow sensor: intake and charge pipes, vacuum hoses. Then a dirty air flow sensor or low fuel pressure.";
        if (n == 172 || n == 175 || n == 2188 || n == 2190) return "Check the air filter and air flow sensor, then for a leaking injector, a stuck purge valve or high fuel pressure.";
        if (n == 299 || n == 2263) return "Check charge pipes, clamps and intercooler for a boost leak, then the wastegate and bypass valve.";
        if (n == 234 || n >= 243 && n <= 246) return "Go easy on the throttle. Check the wastegate, its wiring, and any tuning box or boost changes.";
        if (n == 457 || n == 455 || n == 442 || n == 456) return "Tighten or replace the fuel cap first. It can take several drives to clear. If it returns, have the system smoke-tested.";
        if (n >= 440 && n <= 453 || n == 496) return "Check the purge valve, its hoses and connector.";
        if (n == 420 || n == 430) return "Fix misfires, exhaust leaks and mixture codes first. Then test the rear oxygen sensor before replacing a catalyst. Aftermarket downpipes also cause this.";
        if (n >= 87 && n <= 90 || n >= 190 && n <= 193) return "Check the fuel pumps, pressure sensor and wiring. Stop driving if the engine cuts out or you smell fuel.";
        if (n >= 10 && n <= 25) return "Check engine oil level and condition first, then the cam timing oil valve and its connector.";
        if (n == 128 || n == 125) return "Often a thermostat stuck open. Check the coolant level with the engine cold.";
        if (n >= 30 && n <= 58 || n >= 130 && n <= 161 || n >= 2195 && n <= 2198 || n >= 2270 && n <= 2273) return "Check the sensor's connector and wiring and for exhaust leaks before replacing the sensor. Bank 1 and 2 are the two sides of the V6; sensor 1 is before the catalyst.";
        if (n >= 100 && n <= 113 || n == 68) return "Check the air filter, intake pipe and the sensor's connector.";
        if (n >= 121 && n <= 123 || n >= 221 && n <= 223 || n >= 2101 && n <= 2138) return "Power may be limited. Check the throttle body and pedal connectors, and battery voltage.";
        if (n >= 520 && n <= 523) return "Check the oil level now. If it is fine, have the real oil pressure measured before blaming the sensor.";
        if (n >= 560 && n <= 563 || n == 625 || n == 626) return "Test the battery and alternator, and clean the battery terminals.";
        if (n >= 351 && n <= 356) return "Check the coil's connector, then swap it with another cylinder and see if the code moves.";
        if (n >= 700 && n <= 882) return "Look for codes from the transmission too. Check for leaks. Drive gently, and stop if it slips or bangs into gear.";
        return "Check the part's connector and wiring first. If the code stays after a few drives, have it looked at.";
    }
}
