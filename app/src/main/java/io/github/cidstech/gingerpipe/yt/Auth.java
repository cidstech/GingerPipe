package io.github.cidstech.gingerpipe.yt;

import org.json.JSONObject;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.net.Http;

/**
 * Signs in the way a television does: show a short code, the user approves it at
 * google.com/device, and we receive tokens. GingerPipe never sees the password.
 */
public final class Auth {
    private static final String BASE = "https://www.youtube.com/o/oauth2/";
    private static final String SCOPE = "http://gdata.youtube.com https://www.googleapis.com/auth/youtube-paid-content";
    // Public identifiers of YouTube's own TV web app, served to every visitor of youtube.com/tv.
    private static final String ID = "861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com";
    private static final String KEY = "SboVhoG9s0rNafixCSGGKXAT";

    private static String access;
    private static long expires;

    private Auth() {}

    public static final class Code {
        public String device, user, url;
        public int interval;
        public long expiresAt;
        String clientId, clientKey;
    }

    public static boolean signedIn() { return Prefs.str("auth_refresh", null) != null; }
    public static String name() { return Prefs.str("auth_name", "Your account"); }
    public static String avatar() { return Prefs.str("auth_avatar", null); }

    public static Code begin() throws Exception {
        Code c = new Code();
        String[] app = tvApp();
        c.clientId = app[0]; c.clientKey = app[1];
        JSONObject r = post("device/code", new JSONObject().put("client_id", c.clientId).put("scope", SCOPE)
                .put("device_id", UUID.randomUUID().toString().replace("-", "")).put("device_model", "ytlr::"));
        c.device = r.getString("device_code");
        c.user = r.getString("user_code");
        c.url = r.optString("verification_url", "https://www.google.com/device");
        c.interval = Math.max(5, r.optInt("interval", 5));
        c.expiresAt = System.currentTimeMillis() + r.optLong("expires_in", 1800) * 1000;
        return c;
    }

    /** One poll. True once approved, false while waiting; throws when the code is dead. */
    public static boolean poll(Code c) throws Exception {
        JSONObject r = post("token", new JSONObject().put("client_id", c.clientId).put("client_secret", c.clientKey)
                .put("code", c.device).put("grant_type", "http://oauth.net/grant_type/device/1.0"));
        String err = r.optString("error", "");
        if (err.length() > 0) {
            if ("slow_down".equals(err)) c.interval += 5;
            if ("authorization_pending".equals(err) || "slow_down".equals(err)) return false;
            throw new IOException("access_denied".equals(err) ? "Sign-in was declined." : "The code expired. Try again.");
        }
        synchronized (Auth.class) {
            access = r.getString("access_token");
            expires = System.currentTimeMillis() + r.optLong("expires_in", 3600) * 1000 - 60000;
            Prefs.put("auth_client", c.clientId);
            Prefs.put("auth_key", c.clientKey);
            Prefs.put("auth_refresh", r.getString("refresh_token"));
        }
        try { YouTube.loadAccount(); } catch (Exception ignored) { /* cosmetic only */ }
        return true;
    }

    /** A valid access token, or null when signed out. Blocking. */
    static synchronized String token() throws Exception {
        String refresh = Prefs.str("auth_refresh", null);
        if (refresh == null) return null;
        if (access != null && System.currentTimeMillis() < expires) return access;
        JSONObject r = post("token", new JSONObject().put("client_id", Prefs.str("auth_client", ID))
                .put("client_secret", Prefs.str("auth_key", KEY)).put("refresh_token", refresh).put("grant_type", "refresh_token"));
        if (r.has("error")) {
            if ("invalid_grant".equals(r.optString("error"))) { signOut(); throw new IOException("Your sign-in expired. Please sign in again."); }
            throw new IOException("Couldn't refresh sign-in: " + r.optString("error"));
        }
        access = r.getString("access_token");
        expires = System.currentTimeMillis() + r.optLong("expires_in", 3600) * 1000 - 60000;
        return access;
    }

    static synchronized void expire() { access = null; }

    public static synchronized void signOut() {
        access = null;
        for (String k : new String[]{"auth_refresh", "auth_client", "auth_key", "auth_name", "auth_avatar"}) Prefs.put(k, null);
    }

    /** Asks Google to forget the token, then signs out locally either way. Blocking. */
    public static void revoke() {
        String t = Prefs.str("auth_refresh", null);
        signOut();
        if (t == null) return;
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/x-www-form-urlencoded");
        try { Http.send("https://oauth2.googleapis.com/revoke", ("token=" + Http.enc(t)).getBytes("UTF-8"), h); } catch (Exception ignored) { }
    }

    private static String[] tvApp() {
        try {
            Map<String, String> h = new HashMap<>();
            h.put("User-Agent", Client.TV.ua);
            Matcher m = Pattern.compile("clientId:\"([-\\w]+\\.apps\\.googleusercontent\\.com)\",\\w+:\"([-\\w]+)\"")
                    .matcher(Http.get("https://www.youtube.com/tv", h));
            if (m.find()) return new String[]{m.group(1), m.group(2)};
        } catch (IOException ignored) { }
        return new String[]{ID, KEY};
    }

    private static JSONObject post(String path, JSONObject body) throws Exception {
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/json");
        h.put("User-Agent", Client.TV.ua);
        try {
            return new JSONObject(Http.send(BASE + path, body.toString().getBytes("UTF-8"), h));
        } catch (Http.Status e) {
            // OAuth reports "still waiting" as an HTTP error with a JSON body.
            try { return new JSONObject(e.body); } catch (Exception notJson) { throw e; }
        }
    }
}
