package io.github.cidstech.gingerpipe.media;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.net.Http;

/** Community-submitted segments to skip (sponsor.ajay.app). */
public final class SponsorBlock {
    public static final class Segment { public long from, to; public String kind; }
    private static final String[][] KINDS = {{"sponsor", "sponsor"}, {"selfpromo", "self-promotion"}, {"interaction", "subscribe reminder"},
            {"intro", "intro"}, {"outro", "end cards"}, {"music_offtopic", "non-music section"}};
    private SponsorBlock() {}

    public static List<Segment> load(String videoId) throws Exception {
        List<Segment> out = new ArrayList<>();
        JSONArray want = new JSONArray();
        for (String[] k : KINDS) if (Prefs.on("sb_" + k[0], k[0].equals("sponsor") || k[0].equals("selfpromo"))) want.put(k[0]);
        if (!Prefs.on("sponsorblock", true) || want.length() == 0) return out;
        // Only a hash prefix leaves the device, so the service can't tell which video this is.
        StringBuilder hash = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(videoId.getBytes("UTF-8"))) hash.append(String.format("%02x", b & 0xff));
        String r;
        try { r = Http.get("https://sponsor.ajay.app/api/skipSegments/" + hash.substring(0, 4) + "?categories=" + Http.enc(want.toString()), null); }
        catch (Http.Status e) { if (e.code == 404) return out; throw e; }
        JSONArray videos = new JSONArray(r);
        for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.getJSONObject(i);
            if (!videoId.equals(v.optString("videoID"))) continue;
            JSONArray s = v.getJSONArray("segments");
            for (int k = 0; k < s.length(); k++) {
                JSONObject x = s.getJSONObject(k);
                if (!"skip".equals(x.optString("actionType", "skip"))) continue;
                Segment g = new Segment();
                g.from = (long) (x.getJSONArray("segment").getDouble(0) * 1000);
                g.to = (long) (x.getJSONArray("segment").getDouble(1) * 1000);
                for (String[] n : KINDS) if (n[0].equals(x.optString("category"))) g.kind = n[1];
                out.add(g);
            }
        }
        return out;
    }
}
