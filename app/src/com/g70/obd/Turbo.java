package com.g70.obd;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Finds out whether this car ever sends the head unit its turbo message (RPM, torque and boost, as Hyundai's N cars do).
 * It only counts what arrives by itself and keeps some of the raw bytes beside the other readings, to compare later.
 */
final class Turbo {
    /** The number of onPowerTorqueTurboBoostReceived(byte[]) in INModeListener. */
    static final int MESSAGE = 4;
    private static final int MOST = 200, LONGEST = 32;

    private final int[] counts = new int[32];
    private final List<String> samples = new ArrayList<>();
    private byte[] last;
    private long began, next, gap;
    private double top;

    Turbo() { start(0); }

    synchronized void start(long now) {
        java.util.Arrays.fill(counts, 0);
        samples.clear();
        last = null;
        began = next = now; gap = 1000; top = 0;
    }

    /** Any message from the performance feed. The data is only kept for the turbo message. */
    synchronized void heard(int code, byte[] data) {
        if (code > 0 && code < counts.length) counts[code]++;
        if (code == MESSAGE && data != null) last = data.clone();
    }

    synchronized void step(Live l, long now) {
        if (l.speed > top) top = l.speed;
        if (last == null || now < next) return;
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < last.length && i < LONGEST; i++) hex.append(String.format(Locale.US, "%02x", last[i] & 255));
        samples.add(String.format(Locale.US, "  %d s, %.0f rpm, %.0f km/h, pedal %.0f, reader boost %s: %s", (now - began) / 1000, l.rpm, l.speed, l.pedal,
            Double.isNaN(l.boost) ? "none" : String.format(Locale.US, "%.1f", l.boost), hex));
        last = null;
        if (samples.size() >= MOST) {       // a long drive: keep every second one and slow down
            for (int i = samples.size() - 1; i > 0; i -= 2) samples.remove(i);
            gap *= 2;
        }
        next = now + gap;
    }

    /** One line for the drive, then the samples. Message 6, the temperatures, shows that listening worked. */
    synchronized String text(String when, long now) {
        StringBuilder b = new StringBuilder(when).append(String.format(Locale.US, ", %d min, top %.0f km/h: turbo messages %d, all by number", (now - began) / 60000, top, counts[MESSAGE]));
        boolean any = false;
        for (int i = 0; i < counts.length; i++) if (counts[i] > 0) { any = true; b.append(' ').append(i).append('=').append(counts[i]); }
        if (!any) b.append(" none");
        b.append('\n');
        for (String s : samples) b.append(s).append('\n');
        return b.toString();
    }
}
