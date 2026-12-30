package io.github.cidstech.gingerpipe.media;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import io.github.cidstech.gingerpipe.net.Http;

/**
 * Lets the system player stream through our own TLS stack. Listens on the loopback interface only
 * and serves nothing but the URLs registered here, under unguessable names.
 */
final class Proxy extends Thread {
    private static Proxy instance;
    private static final int CHUNK = 1 << 20;
    private final ServerSocket server;
    private final Map<String, String[]> routes = Collections.synchronizedMap(new LinkedHashMap<String, String[]>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String[]> e) { return size() > 8; }
    });

    static synchronized Proxy get() throws IOException {
        if (instance == null) { instance = new Proxy(); instance.start(); }
        return instance;
    }

    private Proxy() throws IOException {
        super("proxy");
        setDaemon(true);
        server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
    }

    String url(String target, String ua) {
        String key = UUID.randomUUID().toString();
        routes.put(key, new String[]{target, ua});
        return "http://127.0.0.1:" + server.getLocalPort() + "/" + key + ".mp4";
    }

    @Override public void run() {
        while (true) {
            try {
                final Socket s = server.accept();
                Thread t = new Thread(() -> serve(s), "proxy-client");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) { return; }
        }
    }

    private void serve(Socket s) {
        try {
            s.setSoTimeout(30000);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "ISO-8859-1"));
            String request = r.readLine();
            if (request == null) return;
            String[] parts = request.split(" ");
            long from = 0, to = -1;
            boolean ranged = false;
            for (String l; (l = r.readLine()) != null && l.length() > 0; ) {
                if (l.toLowerCase(java.util.Locale.US).startsWith("range:")) {
                    String v = l.substring(l.indexOf('=') + 1).trim();
                    int dash = v.indexOf('-');
                    from = Long.parseLong(v.substring(0, dash));
                    if (dash < v.length() - 1) to = Long.parseLong(v.substring(dash + 1));
                    ranged = true;
                }
            }
            String key = parts.length < 2 ? "" : parts[1].replace("/", "").replace(".mp4", "");
            String[] target = routes.get(key);
            OutputStream out = s.getOutputStream();
            if (target == null) { out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("US-ASCII")); return; }

            long total = -1, at = from;
            byte[] buf = new byte[32768];
            // Asking for one piece at a time avoids YouTube's throttling of long requests.
            while (total < 0 || at <= to) {
                Map<String, String> h = new HashMap<>();
                h.put("User-Agent", target[1]);
                long end = at + CHUNK - 1;
                if (to >= 0) end = Math.min(end, to);
                h.put("Range", "bytes=" + at + "-" + end);
                HttpURLConnection c = Http.open(target[0], h);
                try {
                    int code = c.getResponseCode();
                    if (code != 206) {
                        if (total < 0) out.write(("HTTP/1.1 " + code + " Upstream\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
                        return;
                    }
                    if (total < 0) {
                        String cr = c.getHeaderField("Content-Range");
                        total = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1).trim());
                        if (to < 0 || to >= total) to = total - 1;
                        out.write(("HTTP/1.1 " + (ranged ? "206 Partial Content" : "200 OK") + "\r\nContent-Type: video/mp4\r\nAccept-Ranges: bytes\r\nContent-Length: "
                                + (to - from + 1) + (ranged ? "\r\nContent-Range: bytes " + from + "-" + to + "/" + total : "")
                                + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
                        if (parts[0].equals("HEAD")) return;
                    }
                    InputStream in = c.getInputStream();
                    int n;
                    long before = at;
                    while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); at += n; }
                    if (at == before) return;
                } finally { c.disconnect(); }
            }
            out.flush();
        } catch (Exception ignored) {
            // The player closes its connection whenever it seeks.
        } finally {
            try { s.close(); } catch (IOException ignored) { }
        }
    }
}
