package io.github.cidstech.gingerpipe.media;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.net.Http;
import io.github.cidstech.gingerpipe.yt.J;
import io.github.cidstech.gingerpipe.yt.Stream;

/** A loaded caption track. */
public final class Captions {
    private static final class Line { long from, to; String text; }
    private final List<Line> lines = new ArrayList<>();

    public static Captions load(Stream.Caption c, String translateTo) throws Exception {
        String url = c.url + "&fmt=json3" + (translateTo == null ? "" : "&tlang=" + translateTo);
        return parse(Http.get(url.startsWith("/") ? "https://www.youtube.com" + url : url, null));
    }

    static Captions parse(String json) throws Exception {
        Captions out = new Captions();
        JSONArray ev = J.arr(new JSONObject(json), "events");
        for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.optJSONObject(i);
            if (e == null || !e.has("segs") || e.optInt("aAppend") == 1) continue;
            StringBuilder b = new StringBuilder();
            JSONArray segs = e.optJSONArray("segs");
            for (int k = 0; k < segs.length(); k++) b.append(segs.optJSONObject(k).optString("utf8"));
            String t = b.toString().trim();
            if (t.length() == 0) continue;
            Line l = new Line();
            l.from = e.optLong("tStartMs");
            l.to = l.from + e.optLong("dDurationMs", 3000);
            l.text = t;
            // Automatic captions overlap; keep at most two on screen.
            if (out.lines.size() > 1) { Line old = out.lines.get(out.lines.size() - 2); old.to = Math.min(old.to, l.from); }
            out.lines.add(l);
        }
        return out;
    }

    public String at(long ms) {
        StringBuilder b = new StringBuilder();
        for (Line l : lines) {
            if (l.from > ms) break;
            if (ms < l.to) b.append(b.length() > 0 ? "\n" : "").append(l.text);
        }
        return b.toString();
    }
}
