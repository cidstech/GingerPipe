package io.github.cidstech.gingerpipe.yt;

import org.json.JSONException;
import org.json.JSONObject;

import io.github.cidstech.gingerpipe.Prefs;

/** The YouTube apps GingerPipe can introduce itself as. */
public enum Client {
    /** Browsing without an account. */
    WEB(1, "WEB", "2.20261222.00.00", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"),
    /** Everything tied to the signed-in account. */
    TV(7, "TVHTML5", "7.20261220.19.00", "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)"),
    /** Main playback client: every codec and audio track, plain URLs. */
    VISIONOS(101, "VISIONOS", "1.02", "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            "deviceMake", "Apple", "deviceModel", "RealityDevice17,1", "osName", "visionOS", "osVersion", "26.5.23O471"),
    /** H.264 only, but also plays videos made for kids. */
    IOS_PRODUCER(92, "IOS_PRODUCER", "0.147.945", "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            "deviceMake", "Apple", "deviceModel", "iPhone16,2", "osName", "iPhone", "osVersion", "18.3.2.22D82"),
    /** The one that still hands out itag 18, a single 360p file the oldest devices can play. */
    ANDROID(3, "ANDROID", "21.26.364", "com.google.android.youtube/21.26.364 (Linux; U; Android 11) gzip",
            "osName", "Android", "osVersion", "11", "androidSdkVersion", "30");

    public final int id;
    public final String name, version, ua;
    private final String[] extra;

    Client(int id, String name, String version, String ua, String... extra) {
        this.id = id; this.name = name; this.version = version; this.ua = ua; this.extra = extra;
    }

    JSONObject context(String visitor) throws JSONException {
        JSONObject c = new JSONObject().put("clientName", name).put("clientVersion", version)
                .put("hl", Prefs.language()).put("gl", Prefs.country());
        for (int i = 0; i < extra.length; i += 2) c.put(extra[i], extra[i + 1]);
        if (visitor != null) c.put("visitorData", visitor);
        JSONObject ctx = new JSONObject().put("client", c);
        if (Prefs.on("restricted_mode", false)) ctx.put("user", new JSONObject().put("enableSafetyMode", true));
        return ctx;
    }
}
