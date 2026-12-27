package com.g70.obd;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/** The app's side of the feed. Reconnects by itself; latest is null while there is no connection. */
final class Link extends Thread {
    volatile Live latest;
    private volatile boolean stop;
    private volatile LocalSocket socket;

    private static LocalSocket open(String first) throws IOException {
        LocalSocket s = new LocalSocket();
        try {
            s.connect(new LocalSocketAddress(Feed.SOCKET));
            s.setSoTimeout(3000);
            s.getOutputStream().write((first + "\n").getBytes("UTF-8"));
            return s;
        } catch (IOException e) { s.close(); throw e; }
    }

    @Override public void run() {
        while (!stop) {
            try {
                LocalSocket s = socket = open("watch");
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                for (String l; !stop && (l = r.readLine()) != null; ) latest = Live.parse(l);
            } catch (IOException e) { /* the feed is not running, or stopped: try again */ }
            latest = null;
            close();
            try { if (!stop) sleep(1500); } catch (InterruptedException e) { return; }
        }
    }

    private void close() {
        LocalSocket s = socket;
        if (s != null) try { s.shutdownInput(); s.close(); } catch (IOException e) { /* already closed */ }
    }

    void end() { stop = true; interrupt(); close(); }

    interface Answer { void got(String text); }

    /** Sends one command, then gives the answer on the calling view's thread: "ok", something to tell the driver, or null without an answer. */
    static void send(final String command, final android.os.Handler ui, final Answer done) {
        new Thread("command") { @Override public void run() {
            String a = null;
            try {
                LocalSocket s = open(command);
                s.setSoTimeout(180000);         // a long report, or a week of logs to a slow USB drive
                try { a = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8")).readLine(); } finally { s.close(); }
            } catch (IOException e) { /* the page still shows the old value */ }
            final String answer = a;
            ui.post(new Runnable() { @Override public void run() { done.got(answer); } });
        } }.start();
    }
}
