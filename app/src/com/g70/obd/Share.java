package com.g70.obd;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.SecureRandom;

/**
 * A small web page with one report, for a phone on the same Wi-Fi. It listens only on the Wi-Fi address and only while
 * the send screen is open, and answers only to a random address that is inside the QR code. Nothing can be changed
 * through it. No Android, so it can be tested on a PC.
 */
final class Share {
    private final ServerSocket server;
    private final String report, data, key;
    private final java.util.concurrent.Semaphore room = new java.util.concurrent.Semaphore(8);
    volatile boolean opened;                // a phone has loaded the page

    Share(InetAddress on, String report, String data) throws IOException {
        this.report = report;
        this.data = data;
        key = String.format("%08x", new SecureRandom().nextInt());
        server = new ServerSocket(0, 8, on);
        Thread t = new Thread("share") { @Override public void run() { accept(); } };
        t.setDaemon(true);
        t.start();
    }

    String url() { return "http://" + server.getInetAddress().getHostAddress() + ":" + server.getLocalPort() + "/" + key + "/"; }

    void close() { try { server.close(); } catch (IOException e) { /* already closed */ } }

    private void accept() {
        while (!server.isClosed()) try {
            final Socket s = server.accept();
            if (server.isClosed() || !room.tryAcquire()) { s.close(); continue; }
            Thread t = new Thread("phone") { @Override public void run() {
                try { s.setSoTimeout(8000); answer(s); } catch (IOException e) { /* the phone went away */ }
                finally { room.release(); try { s.close(); } catch (IOException e) { /* already closed */ } }
            } };
            t.setDaemon(true);
            t.start();
        } catch (IOException e) { /* closed, or a connection that failed at once */ }
    }

    private void answer(Socket s) throws IOException {
        InputStream in = s.getInputStream();
        StringBuilder b = new StringBuilder();
        for (int c; b.length() < 8000 && b.indexOf("\r\n\r\n") < 0 && (c = in.read()) >= 0; ) b.append((char) c);
        String[] first = b.toString().split("\r\n", 2)[0].split(" ");
        if (first.length < 2) return;
        String p = first[1], root = "/" + key + "/";
        if (!first[0].equals("GET")) send(s, "405 Method Not Allowed", "text/plain", "", "Only GET");
        else if (p.equals(root)) { opened = true; send(s, "200 OK", "text/html", "", page()); }
        else if (p.equals(root + "report.txt")) send(s, "200 OK", "text/plain", "Content-Disposition: attachment; filename=\"g70-report.txt\"\r\n", report);
        else if (p.equals(root + "data.csv")) send(s, "200 OK", "text/csv", "Content-Disposition: attachment; filename=\"g70-all-readings.csv\"\r\n", data);
        else send(s, "404 Not Found", "text/plain", "", "Not here. Scan the code on the car's screen again.");
    }

    private static void send(Socket s, String status, String type, String more, String text) throws IOException {
        byte[] b = text.getBytes("UTF-8");
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + b.length
                + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n" + more + "Connection: close\r\n\r\n").getBytes("US-ASCII"));
        o.write(b);
        o.flush();
    }

    private static String safe(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private String page() {
        return "<!DOCTYPE html><html lang=en><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>G70 Garage report</title>"
                + "<style>body{font:17px/1.45 system-ui,sans-serif;background:#0e1216;color:#e6e2df;margin:0 auto;padding:18px;max-width:640px}h1{font-size:23px;margin:0 0 6px}"
                + "label{display:block;margin-top:14px;color:#b5b0ab}input,textarea{box-sizing:border-box;width:100%;font:inherit;color:#fff;background:#1a2026;border:1px solid #46505a;border-radius:8px;padding:10px;margin-top:4px}"
                + "button{font:600 19px system-ui,sans-serif;width:100%;padding:15px;margin:20px 0 6px;border:0;border-radius:10px;background:#4aa3c8;color:#06202b}a{color:#7cc4e2}#all{height:180px;font:12px monospace}#ok{min-height:25px;color:#8fd39c}</style>"
                + "<h1>Send this to an AI</h1><p>Answer what you can, tap <b>Copy report</b>, then paste it into any AI app: ChatGPT, Claude, Gemini, Copilot or another.</p>"
                + "<label>Year, engine and mileage<input id=a placeholder='2022, 3.3T, 50,000 km'></label>"
                + "<label>What did you notice, and when?<textarea id=b rows=3 placeholder='It shook when I accelerated'></textarea></label>"
                + "<label>Recent repairs or modifications<textarea id=c rows=2 placeholder='New spark plugs in summer, or none'></textarea></label>"
                + "<button id=go>Copy report</button><div id=ok role=status></div>"
                + "<p><a href=report.txt>Save as a file</a> (without your answers) &nbsp; <a href=data.csv>All readings</a></p>"
                + "<p>The report has no VIN, location or phone details. An AI can be wrong: ask a mechanic before expensive repairs.</p>"
                + "<label>The report<textarea id=all readonly>" + safe(report) + "</textarea></label>"
                + "<script>var t=document.getElementById('all'),base=t.value,none=" + quote(Report.OWNER) + ";function v(i){return document.getElementById(i).value.trim()}"
                + "function fill(){var s=[];if(v('a'))s.push('Car: '+v('a'));if(v('b'))s.push('What they noticed: '+v('b'));if(v('c'))s.push('Recent repairs or modifications: '+v('c'));"
                + "t.value=s.length?base.replace(none,function(){return s.join('\\n')}):base}['a','b','c'].forEach(function(i){document.getElementById(i).oninput=fill});"
                + "document.getElementById('go').onclick=function(){fill();t.focus();t.select();t.setSelectionRange(0,t.value.length);var k=false;try{k=document.execCommand('copy')}catch(e){}"
                + "document.getElementById('ok').textContent=k?'Copied. Now paste it into your AI app.':'Your browser did not allow it. Hold a finger on the report below, choose Select all, then Copy.'};</script></html>";
    }

    private static String quote(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
}
