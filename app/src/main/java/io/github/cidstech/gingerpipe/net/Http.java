package io.github.cidstech.gingerpipe.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** The small amount of HTTP this app needs, on top of HttpURLConnection. */
public final class Http {
    public static final String BROWSER_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36";
    private Http() {}

    public static final class Status extends IOException {
        public final int code;
        public final String body;
        Status(int code, String body) { super("HTTP " + code); this.code = code; this.body = body; }
    }

    public static HttpURLConnection open(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setUseCaches(false);
        if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
        if (headers == null || !headers.containsKey("User-Agent")) c.setRequestProperty("User-Agent", BROWSER_UA);
        return c;
    }

    public static String get(String url, Map<String, String> headers) throws IOException { return send(url, null, headers); }

    /** GET when body is null, otherwise POST. Retries once if a pooled connection turned out dead. */
    public static String send(String url, byte[] body, Map<String, String> headers) throws IOException {
        try {
            return once(url, body, headers);
        } catch (Status e) {
            throw e;
        } catch (IOException e) {
            return once(url, body, headers);
        }
    }

    /** POSTs and parses the JSON answer as it arrives, see LeanJson. */
    public static JSONObject json(String url, byte[] body, Map<String, String> headers) throws IOException, JSONException {
        try { return onceJson(url, body, headers); }
        catch (Status e) { throw e; }
        catch (IOException e) { return onceJson(url, body, headers); }
    }

    private static JSONObject onceJson(String url, byte[] body, Map<String, String> headers) throws IOException, JSONException {
        HttpURLConnection c = open(url, headers);
        try {
            InputStream in = exchange(c, body);
            int code = c.getResponseCode();
            if (code >= 400) throw new Status(code, in == null ? "" : new String(readAll(in), "UTF-8"));
            try { return LeanJson.parse(new InputStreamReader(in, "UTF-8")); } finally { in.close(); }
        } finally { c.disconnect(); }
    }

    /** Sends the request and returns the decompressed answer. */
    private static InputStream exchange(HttpURLConnection c, byte[] body) throws IOException {
        c.setRequestProperty("Accept-Encoding", "gzip");
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setFixedLengthStreamingMode(body.length);
            OutputStream o = c.getOutputStream();
            o.write(body);
            o.close();
        }
        InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        return in != null && "gzip".equalsIgnoreCase(c.getContentEncoding()) ? new GZIPInputStream(in, 16384) : in;
    }

    private static String once(String url, byte[] body, Map<String, String> headers) throws IOException {
        HttpURLConnection c = open(url, headers);
        try {
            InputStream in = exchange(c, body);
            int code = c.getResponseCode();
            String text = "";
            if (in != null) try { text = new String(readAll(in), "UTF-8"); } finally { in.close(); }
            if (code >= 400) throw new Status(code, text);
            return text;
        } finally {
            c.disconnect();
        }
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(32768);
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        return out.toByteArray();
    }

    public static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { throw new RuntimeException(e); }
    }
}
