package io.github.cidstech.gingerpipe.net;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.Reader;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Parses JSON straight from the network and never stores the parts we don't use. YouTube's answers
 * run past a megabyte, mostly tracking, menus and advertising; Android 2.3 phones have a heap of
 * 24 - 32 MB for everything. Dropping it here is also what makes scrolling quick on old hardware.
 */
public final class LeanJson {
    private static final Set<String> DROP = new HashSet<>(Arrays.asList(
            "trackingParams", "clickTrackingParams", "loggingDirectives", "loggingContext", "responseContext", "commandMetadata",
            "accessibility", "accessibilityData", "themedPalette", "topbar", "sheetViewModel", "unifiedSharePanelRenderer",
            "watchEndpointSupportedOnesieConfig", "playerParams", "inlinePlayerData", "attachmentRuns", "styleRuns", "commandRuns",
            "thumbnailHoverOverlayToggleActionsViewModel", "thumbnailOverlayToggleButtonRenderer", "lottieData", "hotkeyDialog",
            "inlinePlaybackEndpoint", "richThumbnail", "movingThumbnailRenderer", "ustreamerConfig", "sequenceParams", "serviceEndpoints",
            "adPlacements", "adSlots", "playerAds", "attestation", "adBreakHeartbeatParams", "adSlotRenderer", "confirmDialogRenderer",
            "genAiFeedbackFormViewModel", "modalWithTitleAndButtonRenderer", "playerSettingsMenuData", "cinematicContainerRenderer"));

    private final Reader in;
    private final char[] buf = new char[8192];
    private int pos, len;
    private final StringBuilder sb = new StringBuilder(256);
    private final Map<String, String> names = new HashMap<>();
    private int depth;

    private LeanJson(Reader in) { this.in = in; }

    public static JSONObject parse(Reader in) throws IOException, JSONException {
        LeanJson p = new LeanJson(in);
        Object v = p.value(true);
        if (!(v instanceof JSONObject)) throw new JSONException("Expected an object");
        return (JSONObject) v;
    }

    private int peek() throws IOException {
        if (pos == len) { len = in.read(buf, 0, buf.length); pos = 0; if (len <= 0) { len = 0; return -1; } }
        return buf[pos];
    }
    private int next() throws IOException { int c = peek(); if (c >= 0) pos++; return c; }
    private int token() throws IOException { int c; while ((c = peek()) == ' ' || c == '\n' || c == '\r' || c == '\t') pos++; return c; }

    private Object value(boolean keep) throws IOException, JSONException {
        int c = token();
        if (c == '{') {
            if (++depth > 400) throw new JSONException("Nested too deeply");
            pos++;
            JSONObject o = keep ? new JSONObject() : null;
            if (token() == '}') { pos++; depth--; return o; }
            while (true) {
                if (token() != '"') throw new JSONException("Expected a name");
                String k = string(keep);
                if (token() != ':') throw new JSONException("Expected ':'");
                pos++;
                boolean want = keep && !DROP.contains(k);
                if (want) { String s = names.get(k); if (s == null) names.put(k, s = k); k = s; }
                Object v = value(want);
                if (want) o.put(k, v);
                c = token();
                pos++;
                if (c == '}') { depth--; return o; }
                if (c != ',') throw new JSONException("Expected ','");
            }
        }
        if (c == '[') {
            if (++depth > 400) throw new JSONException("Nested too deeply");
            pos++;
            JSONArray a = keep ? new JSONArray() : null;
            if (token() == ']') { pos++; depth--; return a; }
            while (true) {
                Object v = value(keep);
                if (keep) a.put(v);
                c = token();
                pos++;
                if (c == ']') { depth--; return a; }
                if (c != ',') throw new JSONException("Expected ','");
            }
        }
        if (c == '"') return string(keep);
        sb.setLength(0);
        while ((c = peek()) >= 0 && c != ',' && c != '}' && c != ']' && c > ' ') { sb.append((char) c); pos++; }
        if (sb.length() == 0) throw new JSONException("Unexpected end");
        if (!keep) return null;
        String s = sb.toString();
        if (s.equals("true")) return Boolean.TRUE;
        if (s.equals("false")) return Boolean.FALSE;
        if (s.equals("null")) return JSONObject.NULL;
        try {
            if (s.indexOf('.') >= 0 || s.indexOf('e') >= 0 || s.indexOf('E') >= 0) return Double.valueOf(s);
            long n = Long.parseLong(s);
            return n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE ? (Object) (int) n : (Object) n;
        } catch (NumberFormatException e) { throw new JSONException("Bad value: " + s); }
    }

    private String string(boolean keep) throws IOException, JSONException {
        pos++;
        sb.setLength(0);
        while (true) {
            int c = next();
            if (c < 0) throw new JSONException("Unterminated string");
            if (c == '"') return keep ? sb.toString() : null;
            if (c == '\\') {
                c = next();
                switch (c) {
                    case 'n': c = '\n'; break;
                    case 't': c = '\t'; break;
                    case 'r': c = '\r'; break;
                    case 'b': c = '\b'; break;
                    case 'f': c = '\f'; break;
                    case 'u':
                        int u = 0;
                        for (int i = 0; i < 4; i++) { int d = Character.digit((char) next(), 16); if (d < 0) throw new JSONException("Bad escape"); u = u << 4 | d; }
                        c = u;
                        break;
                    default: if (c < 0) throw new JSONException("Unterminated string");
                }
            }
            if (keep) sb.append((char) c);
        }
    }
}
