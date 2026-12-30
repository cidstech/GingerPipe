package io.github.cidstech.gingerpipe.yt;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Forgiving JSON navigation: anything missing is null, never an exception. */
public final class J {
    private J() {}

    /** Walks a slash-separated path; numeric steps index arrays. */
    public static Object at(Object o, String path) {
        for (String k : path.split("/")) {
            if (o instanceof JSONObject) o = ((JSONObject) o).opt(k);
            else if (o instanceof JSONArray) {
                try { o = ((JSONArray) o).opt(Integer.parseInt(k)); } catch (NumberFormatException e) { return null; }
            } else return null;
        }
        return o == JSONObject.NULL ? null : o;
    }
    public static JSONObject obj(Object o, String path) { Object v = at(o, path); return v instanceof JSONObject ? (JSONObject) v : null; }
    public static JSONArray arr(Object o, String path) { Object v = at(o, path); return v instanceof JSONArray ? (JSONArray) v : new JSONArray(); }
    public static String str(Object o, String path) {
        Object v = at(o, path);
        return v == null || v instanceof JSONObject || v instanceof JSONArray ? null : v.toString();
    }
    public static long num(Object o, String path) {
        try { return Long.parseLong(str(o, path)); } catch (Exception e) { return 0; }
    }

    /** Reads any of YouTube's text shapes: simpleText, runs, content, or a bare string. */
    public static String text(Object o, String path) {
        Object v = path.length() == 0 ? o : at(o, path);
        if (v instanceof String) return (String) v;
        if (!(v instanceof JSONObject)) return null;
        JSONObject t = (JSONObject) v;
        if (t.has("simpleText")) return t.optString("simpleText");
        if (t.has("content") && t.opt("content") instanceof String) return t.optString("content");
        JSONArray runs = t.optJSONArray("runs");
        if (runs == null) return null;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) b.append(runs.optJSONObject(i) == null ? "" : runs.optJSONObject(i).optString("text"));
        return b.toString();
    }

    /** First value stored under a key anywhere below o. */
    public static Object find(Object o, String key) {
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            Object hit = j.opt(key);
            if (hit != null && hit != JSONObject.NULL) return hit;
            for (Iterator<String> it = j.keys(); it.hasNext(); ) {
                Object r = find(j.opt(it.next()), key);
                if (r != null) return r;
            }
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) {
                Object r = find(a.opt(i), key);
                if (r != null) return r;
            }
        }
        return null;
    }

    public static List<Object> all(Object o, String key) { List<Object> l = new ArrayList<>(); all(o, key, l); return l; }
    private static void all(Object o, String key, List<Object> out) {
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            for (Iterator<String> it = j.keys(); it.hasNext(); ) {
                String k = it.next();
                if (k.equals(key)) out.add(j.opt(k));
                all(j.opt(k), key, out);
            }
        } else if (o instanceof JSONArray) {
            for (int i = 0; i < ((JSONArray) o).length(); i++) all(((JSONArray) o).opt(i), key, out);
        }
    }

    /** Largest image in a thumbnails/sources array that is not wider than needed (or the biggest there is). */
    public static String image(Object list, int wantWidth) {
        if (!(list instanceof JSONArray)) return null;
        String best = null;
        int bestW = -1;
        JSONArray a = (JSONArray) list;
        for (int i = 0; i < a.length(); i++) {
            JSONObject t = a.optJSONObject(i);
            if (t == null) continue;
            int w = t.optInt("width", 1);
            boolean better = bestW < 0 || (bestW < wantWidth ? w > bestW : w >= wantWidth && w < bestW);
            if (better) { bestW = w; best = t.optString("url"); }
        }
        return best != null && best.startsWith("//") ? "https:" + best : best;
    }
}
