package com.g70.obd;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Keeps an optional classic Bluetooth OBD adapter connected while the engine runs. It must NOT be paired with the head
 * unit: the head unit takes every paired device for a phone, tries to play its music every few seconds, and then
 * cuts the link, this one included. It waits until the engine has run for a while, because the head unit asks the
 * same computers for their codes right after a start.
 */
final class Elm extends Thread {
    static final int NONE = 0, WAITING = 1, CONNECTING = 2, LIVE = 3, FAILED = 4, OTHER_CAR = 5;
    static final String FILE = "adapter.txt";
    private static final UUID SERIAL = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final long START_MS = 40000;

    private volatile boolean wanted, busy, again, detail;
    private volatile int state = CONNECTING;
    private volatile double carRpm = Double.NaN;
    private volatile Session session;
    private long runningSince;

    Elm() { super("adapter"); setDaemon(true); }

    /** Adapters say what they are in their name. Others can be chosen from the list by hand. */
    static boolean looksRight(String name) {
        return name != null && name.toLowerCase(Locale.US).matches(".*(obd|elm ?327|v-?link|vgate|icar|veepeak|konnwei|viecar|scan ?tool).*");
    }

    /** Adds the adapter's readings. Called by the feed's loop; on is the user's setting, watched whether the app is open, recording whether this drive is being logged. */
    void fill(Live l, long now, boolean on, boolean watched, boolean recording) {
        if (!l.running) runningSince = 0; else if (runningSince == 0) runningSince = now;
        on &= new File(Feed.DIR, FILE).exists();
        wanted = on && runningSince > 0 && now - runningSince >= START_MS;
        busy = watched;
        detail = recording;
        carRpm = l.running ? l.rpm : Double.NaN;
        l.adapter = !on ? NONE : wanted ? state : WAITING;
        Session s = session;
        if (wanted && s != null && s.fill(l)) l.adapter = LIVE;
    }

    /** Another adapter was chosen: drop the current one and do not wait. */
    void changed() { again = true; }

    @Override public void run() {
        int tries = 0;
        while (true) {
            try {
                if (!wanted) { tries = 0; state = CONNECTING; sleep(500); continue; }
                if (again) { again = false; tries = 0; state = CONNECTING; }
                BluetoothDevice d = find();
                long pause = 5000;
                if (d != null) {
                    long t = SystemClock.elapsedRealtime();
                    try { talk(d, tries); }
                    catch (Session.WrongCar e) { System.out.println("adapter: " + e.getMessage()); state = OTHER_CAR; pause = 600000; }
                    catch (IOException e) { System.out.println("adapter: " + e.getMessage()); }
                    finally { session = null; }
                    if (SystemClock.elapsedRealtime() - t > 60000) tries = 0;     // it worked for a while
                    // Trying too often would get in the way of the phone.
                    if (state != OTHER_CAR) { state = ++tries < 6 ? CONNECTING : FAILED; pause = tries < 7 ? 5000 << Math.min(tries - 1, 3) : 300000; }
                }
                for (long t = SystemClock.elapsedRealtime(); wanted && !again && SystemClock.elapsedRealtime() - t < pause; ) sleep(500);
            } catch (InterruptedException e) { return;
            } catch (RuntimeException e) { System.out.println("adapter: " + e); SystemClock.sleep(30000); }
        }
    }

    /** The adapter chosen in the app: one line with its address. */
    private static BluetoothDevice find() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        try {
            List<String> l = Feed.lines(new File(Feed.DIR, FILE));
            if (a != null && a.isEnabled() && !l.isEmpty() && BluetoothAdapter.checkBluetoothAddress(l.get(0))) return a.getRemoteDevice(l.get(0));
        } catch (IOException e) { System.out.println("adapter: " + e.getMessage()); }
        return null;
    }

    /**
     * Straight to the serial channel, without pairing. Nearly all adapters use channel 1. Now and then another way is
     * tried for the ones that do not; that way can make the adapter ask for a PIN, which this head unit refuses.
     */
    private static BluetoothSocket socket(BluetoothDevice d, int tries) throws IOException {
        if (tries % 6 == 4) return d.createInsecureRfcommSocketToServiceRecord(SERIAL);
        try { return (BluetoothSocket) BluetoothDevice.class.getMethod("createInsecureRfcommSocket", int.class).invoke(d, tries % 6 == 3 ? 2 : 1); }
        catch (Exception e) { throw new IOException("this head unit has no direct serial connection: " + e); }
    }

    private void talk(BluetoothDevice d, int tries) throws IOException, InterruptedException {
        BluetoothSocket b = socket(d, tries);
        try {
            b.connect();
            Session s = new Session(b.getInputStream(), b.getOutputStream(), 4000);
            s.open();
            System.out.println("adapter connected");
            session = s;
            while (wanted && !again) { s.detail = detail; s.step(carRpm); if (!busy) sleep(100); }
        } finally {
            try { b.close(); } catch (IOException e) { /* already closed */ }
        }
    }
}
