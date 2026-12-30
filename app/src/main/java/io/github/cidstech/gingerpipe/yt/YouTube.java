package io.github.cidstech.gingerpipe.yt;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.net.Http;

/** Every conversation with YouTube. All methods block; call them through App.bg(). */
public final class YouTube {
    private static final String API = "https://www.youtube.com/youtubei/v1/";
    public static final String MUSIC = "UC-9-kyTW8ZkZNDHQJ6FgpwQ", GAMING = "UCOpNcN46UbXVtpKMrmU4Abg",
            NEWS = "UCYfdidRxbB8Qhf0Nx7ioOYw", SPORTS = "UCEgdi0XIXXZ-qJOFPf4JSKw", LIVE = "UC4R8DWoMoI7CAwX8_LjQHig";
    private static String visitor;
    private static String webVersion;

    private YouTube() {}

    /** YouTube challenges requests that carry no visitor id, so fetch one and keep it. */
    private static synchronized String visitor() throws IOException {
        if (visitor != null) return visitor;
        String saved = Prefs.str("visitor", null);
        long at = Prefs.raw().getLong("visitor_at", 0);
        if (saved != null && System.currentTimeMillis() - at < 6 * 3600000L && System.currentTimeMillis() >= at) {
            webVersion = Prefs.str("web_version", null);
            return visitor = saved;
        }
        Map<String, String> h = new HashMap<>();
        h.put("Cookie", "SOCS=CAI"); // decline optional cookies instead of getting the consent page
        String page = Http.get("https://www.youtube.com/?hl=en", h);
        Matcher m = Pattern.compile("\"visitorData\":\"([^\"]+)\"").matcher(page);
        if (!m.find()) throw new IOException("YouTube didn't return a visitor id");
        try { visitor = new JSONArray("[\"" + m.group(1) + "\"]").getString(0); } catch (JSONException e) { visitor = m.group(1); }
        m = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"").matcher(page);
        if (m.find()) webVersion = m.group(1);
        Prefs.put("visitor", visitor);
        Prefs.put("web_version", webVersion);
        Prefs.raw().edit().putLong("visitor_at", System.currentTimeMillis()).commit();
        return visitor;
    }

    private static synchronized void newVisitor() { visitor = null; Prefs.put("visitor", null); }

    private static JSONObject call(Client c, String endpoint, JSONObject body, boolean account) throws Exception {
        String token = account ? Auth.token() : null;
        String v = visitor();
        JSONObject ctx = c.context(v);
        String version = c.version;
        if (c == Client.WEB && webVersion != null) { version = webVersion; ctx.getJSONObject("client").put("clientVersion", version); }
        body.put("context", ctx);
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/json");
        h.put("User-Agent", c.ua);
        h.put("X-YouTube-Client-Name", String.valueOf(c.id));
        h.put("X-YouTube-Client-Version", version);
        h.put("X-Goog-Visitor-Id", v);
        if (c == Client.WEB || c == Client.TV) h.put("Origin", "https://www.youtube.com");
        if (token != null) h.put("Authorization", "Bearer " + token);
        try {
            return Http.json(API + endpoint + "?prettyPrint=false", body.toString().getBytes("UTF-8"), h);
        } catch (Http.Status e) {
            if (e.code == 401 && token != null) Auth.expire();
            throw e;
        }
    }

    public static Page browse(String browseId, String params) throws Exception {
        JSONObject r = call(Client.WEB, "browse", new JSONObject().put("browseId", browseId).put("params", params), false);
        Page p = Parser.page(r);
        p.header = header(r, browseId);
        return tidy(p);
    }

    /** A page belonging to the signed-in account, e.g. FEsubscriptions, FEhistory, VLWL. */
    public static Page account(String browseId) throws Exception {
        return tidy(Parser.page(call(Client.TV, "browse", new JSONObject().put("browseId", browseId), true)));
    }

    public static Page more(String token, boolean account, boolean search) throws Exception {
        return tidy(Parser.page(call(account ? Client.TV : Client.WEB, search ? "search" : "browse",
                new JSONObject().put("continuation", token), account)));
    }

    /** What to Watch: the account's recommendations, or a mix of what's popular when signed out. */
    public static Page home() throws Exception {
        if (Auth.signedIn()) return account("FEwhat_to_watch");
        Page out = new Page();
        String[][] sources = {{"Music", MUSIC}, {"Gaming", GAMING}, {"News", NEWS}, {"Sports", SPORTS}};
        Exception failure = null;
        for (String[] s : sources) {
            try {
                Page p = browse(s[1], null);
                int n = 0;
                for (Item i : p.items) {
                    if (i.type != Item.VIDEO) continue;
                    if (n == 0) out.items.add(Item.header("Popular in " + s[0]));
                    out.items.add(i);
                    if (++n == 8) break;
                }
            } catch (Exception e) { failure = e; }
        }
        if (out.items.isEmpty() && failure != null) throw failure;
        return out;
    }

    public static Page search(String query, String filter) throws Exception {
        return tidy(Parser.page(call(Client.WEB, "search", new JSONObject().put("query", query).put("params", filter), false)));
    }

    public static List<String> suggest(String prefix) throws Exception {
        String r = Http.get("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&ie=utf-8&oe=utf-8&hl="
                + Prefs.language() + "&gl=" + Prefs.country() + "&q=" + Http.enc(prefix), null);
        JSONArray a = new JSONArray(r).getJSONArray(1);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        return out;
    }

    /** Recent uploads from YouTube's public RSS feed; powers subscriptions without an account. */
    public static List<Item> uploads(String channelId, String channelName) throws Exception {
        String x = Http.get("https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId, null);
        List<Item> out = new ArrayList<>();
        Matcher m = Pattern.compile("<yt:videoId>([^<]+)</yt:videoId>.*?<title>([^<]*)</title>.*?<published>([^<]+)</published>(?:.*?views=\"(\\d+)\")?", Pattern.DOTALL).matcher(x);
        while (m.find()) {
            Item i = new Item(Item.VIDEO, m.group(1), unescape(m.group(2)));
            i.channel = channelName; i.channelId = channelId;
            i.info = m.group(3); // replaced by a relative date once sorted
            out.add(i);
        }
        return out;
    }

    private static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&");
    }

    private static Page tidy(Page p) {
        boolean hide = Prefs.on("hide_shorts", false);
        List<Item> keep = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Item i : p.items) {
            if (i.type != Item.HEADER && (hide && i.isShort || !seen.add(i.type + i.id))) continue;
            // drop a heading whose whole section was filtered out
            if (i.type == Item.HEADER && !keep.isEmpty() && keep.get(keep.size() - 1).type == Item.HEADER) keep.remove(keep.size() - 1);
            keep.add(i);
        }
        if (!keep.isEmpty() && keep.get(keep.size() - 1).type == Item.HEADER) keep.remove(keep.size() - 1);
        p.items.clear();
        p.items.addAll(keep);
        return p;
    }

    private static Page.Header header(JSONObject r, String id) {
        Page.Header h = new Page.Header();
        h.id = id;
        JSONObject v = J.obj(r, "header/pageHeaderRenderer/content/pageHeaderViewModel");
        h.title = J.text(v, "title/dynamicTextViewModel/text");
        if (h.title == null) h.title = J.str(r, "metadata/channelMetadataRenderer/title");
        if (h.title == null) h.title = J.str(r, "metadata/playlistMetadataRenderer/title");
        if (h.title == null) h.title = J.str(r, "header/pageHeaderRenderer/pageTitle");
        JSONArray rows = J.arr(v, "metadata/contentMetadataViewModel/metadataRows");
        for (int i = 0; i < rows.length(); i++) {
            JSONArray parts = J.arr(rows.opt(i), "metadataParts");
            for (int q = 0; q < parts.length(); q++) h.subtitle = Parser.join(h.subtitle, J.text(parts.opt(q), "text"));
        }
        h.avatar = J.image(J.find(v == null ? null : v.opt("image"), "sources"), 160);
        h.banner = J.image(J.at(v, "banner/imageBannerViewModel/image/sources"), 1060);
        h.description = J.str(r, "metadata/channelMetadataRenderer/description");
        JSONArray tabs = J.arr(r, "contents/twoColumnBrowseResultsRenderer/tabs");
        for (int i = 0; i < tabs.length(); i++) {
            String t = J.str(tabs.opt(i), "tabRenderer/title"), params = J.str(tabs.opt(i), "tabRenderer/endpoint/browseEndpoint/params");
            if (t != null && params != null) h.tabs.add(new String[]{t, params});
        }
        return h;
    }

    /** Finds playable streams, trying each client until one works. */
    public static Stream stream(String id, boolean needProgressive) throws Exception {
        String reason = null;
        Exception failure = null;
        final int rounds = 4;
        for (int round = 0; round < rounds; round++) {
            for (Client c : new Client[]{Client.VISIONOS, Client.IOS_PRODUCER}) {
                try {
                    JSONObject r = call(c, "player", new JSONObject().put("videoId", id).put("contentCheckOk", true).put("racyCheckOk", true), false);
                    String status = J.str(r, "playabilityStatus/status");
                    Stream s = Stream.parse(id, r, c);
                    if ("OK".equals(status) && (s.live ? s.hls != null : !s.video.isEmpty() || !s.audio.isEmpty())) {
                        if (c == Client.VISIONOS && round < rounds - 1 && cutOff(s)) break;
                        if (needProgressive && !s.live) s.progressive = progressive(id);
                        return s;
                    }
                    if (reason == null) {
                        reason = J.str(r, "playabilityStatus/reason");
                        if ("LIVE_STREAM_OFFLINE".equals(status)) throw new IOException(reason == null ? "This live event hasn't started yet." : reason);
                    }
                } catch (Http.Status e) { failure = e; }
            }
            if (reason != null && !reason.contains("bot")) break;
            if (failure != null && round > 0) break;
            newVisitor(); // bot checks and cut-off streams both follow the visitor id
        }
        if (reason != null) throw new IOException(reason);
        throw failure != null ? failure : new IOException("No playable formats for this video.");
    }

    /**
     * About one visitor id in ten gets stream URLs that answer 403 beyond the first minute or so.
     * Asks for two bytes near the end of the smallest file to find out before playing.
     */
    private static boolean cutOff(Stream s) {
        Stream.Fmt smallest = null;
        for (Stream.Fmt f : s.audio) if (f.size > 0 && (smallest == null || f.size < smallest.size)) smallest = f;
        if (s.live || smallest == null) return false;
        long at = smallest.size * 9 / 10;
        Map<String, String> h = new HashMap<>();
        h.put("User-Agent", s.ua);
        h.put("Range", "bytes=" + at + "-" + (at + 1));
        java.net.HttpURLConnection c = null;
        try {
            c = Http.open(smallest.url, h);
            return c.getResponseCode() == 403;
        } catch (IOException e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static Stream.Fmt progressive(String id) {
        try {
            JSONObject r = call(Client.ANDROID, "player", new JSONObject().put("videoId", id).put("contentCheckOk", true).put("racyCheckOk", true), false);
            return Stream.parse(id, r, Client.ANDROID).progressive;
        } catch (Exception e) { return null; }
    }

    public static Watch watch(String id, String playlistId) throws Exception {
        JSONObject r = call(Client.WEB, "next", new JSONObject().put("videoId", id).put("playlistId", playlistId), false);
        Watch w = new Watch();
        w.id = id;
        Object pi = J.find(r, "videoPrimaryInfoRenderer"), si = J.find(r, "videoSecondaryInfoRenderer");
        w.title = J.text(pi, "title");
        w.views = J.text(pi, "viewCount/videoViewCountRenderer/viewCount");
        w.date = J.text(pi, "dateText");
        w.likes = J.str(J.find(J.find(pi, "likeButtonViewModel"), "defaultButtonViewModel"), "buttonViewModel/title");
        w.channel = J.text(si, "owner/videoOwnerRenderer/title");
        w.channelId = J.str(si, "owner/videoOwnerRenderer/navigationEndpoint/browseEndpoint/browseId");
        w.channelAvatar = J.image(J.at(si, "owner/videoOwnerRenderer/thumbnail/thumbnails"), 88);
        w.subscribers = J.text(si, "owner/videoOwnerRenderer/subscriberCountText");
        w.description = J.text(si, "attributedDescription");
        if (w.description == null) w.description = J.text(si, "description");
        if (playlistId != null) {
            JSONArray l = J.arr(r, "contents/twoColumnWatchNextResults/playlist/playlist/contents");
            List<Item> list = new ArrayList<>();
            for (int i = 0; i < l.length(); i++) {
                JSONObject v = J.obj(l.opt(i), "playlistPanelVideoRenderer");
                if (v == null) continue;
                Item it = new Item(Item.VIDEO, J.str(v, "videoId"), J.text(v, "title"));
                it.channel = J.text(v, "longBylineText");
                it.badge = J.text(v, "lengthText");
                it.playlistId = playlistId;
                if (it.id != null && it.title != null) list.add(it);
            }
            if (!list.isEmpty()) {
                w.related.items.add(Item.header(String.valueOf(J.str(r, "contents/twoColumnWatchNextResults/playlist/playlist/title"))));
                w.related.items.addAll(list);
                w.related.items.add(Item.header("Suggestions"));
            }
        }
        Page rel = tidy(Parser.page(wrap(J.at(r, "contents/twoColumnWatchNextResults/secondaryResults"))));
        w.related.items.addAll(rel.items);
        for (Object s : J.all(J.at(r, "contents/twoColumnWatchNextResults/results"), "itemSectionRenderer")) {
            if ("comment-item-section".equals(J.str(s, "sectionIdentifier"))) w.commentsToken = J.str(J.find(s, "continuationCommand"), "token");
        }
        w.commentCount = J.text(J.find(r, "commentsEntryPointHeaderRenderer"), "commentCount");
        chapters(r, w);
        if (Auth.signedIn()) {
            try {
                JSONObject tv = call(Client.TV, "next", new JSONObject().put("videoId", id), true);
                String st = J.str(J.find(tv, "likeButtonRenderer"), "likeStatus");
                w.rating = "LIKE".equals(st) ? 1 : "DISLIKE".equals(st) ? -1 : 0;
                for (Object b : J.all(tv, "subscribeButtonRenderer"))
                    if (w.channelId != null && w.channelId.equals(J.str(b, "channelId"))) w.subscribed = "true".equals(J.str(b, "subscribed"));
                w.accountState = true;
            } catch (Exception ignored) { /* the page still works without it */ }
        }
        if (Prefs.on("show_dislikes", false)) {
            try {
                long d = new JSONObject(Http.get("https://returnyoutubedislikeapi.com/votes?videoId=" + id, null)).optLong("dislikes", -1);
                if (d >= 0) w.dislikes = shortNumber(d);
            } catch (Exception ignored) { }
        }
        return w;
    }

    private static JSONObject wrap(Object o) throws JSONException { return new JSONObject().put("contents", o == null ? new JSONObject() : o); }

    private static void chapters(JSONObject r, Watch w) {
        java.util.TreeMap<Long, String> found = new java.util.TreeMap<>();
        for (Object p : J.all(r, "engagementPanelSectionListRenderer")) {
            if (!String.valueOf(J.str(p, "panelIdentifier")).contains("chapters")) continue;
            for (Object m : J.all(p, "macroMarkersListItemRenderer")) {
                String t = J.text(m, "title");
                if (t != null) found.put(J.num(J.find(m, "watchEndpoint"), "startTimeSeconds") * 1000, t);
            }
        }
        if (found.isEmpty() && w.description != null) {
            Matcher m = Pattern.compile("(?m)^\\W*(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})\\W+(.+)$").matcher(w.description);
            while (m.find()) found.put(((m.group(1) == null ? 0 : Long.parseLong(m.group(1))) * 3600 + Long.parseLong(m.group(2)) * 60 + Long.parseLong(m.group(3))) * 1000, m.group(4).trim());
            if (found.size() < 3 || found.firstKey() != 0) found.clear();
        }
        for (Map.Entry<Long, String> e : found.entrySet()) {
            Watch.Chapter c = new Watch.Chapter();
            c.startMs = e.getKey(); c.title = e.getValue();
            w.chapters.add(c);
        }
    }

    public static Watch.Comments comments(String token) throws Exception {
        JSONObject r = call(Client.WEB, "next", new JSONObject().put("continuation", token), false);
        Watch.Comments out = new Watch.Comments();
        out.count = J.text(J.find(r, "commentsHeaderRenderer"), "countText");
        Map<String, String> replies = new HashMap<>();
        for (Object t : J.all(r, "commentThreadRenderer")) {
            String cid = J.str(J.find(t, "commentViewModel"), "commentId");
            if (cid == null) cid = J.str(t, "commentViewModel/commentViewModel/commentId");
            String tok = J.str(J.find(J.at(t, "replies"), "continuationCommand"), "token");
            if (cid != null && tok != null) replies.put(cid, tok);
        }
        for (Object p : J.all(r, "commentEntityPayload")) {
            Watch.Comment c = new Watch.Comment();
            c.author = J.str(p, "author/displayName");
            c.authorId = J.str(p, "author/channelId");
            c.avatar = J.str(p, "author/avatarThumbnailUrl");
            c.creator = "true".equals(J.str(p, "author/isCreator"));
            c.text = J.text(p, "properties/content");
            c.when = J.str(p, "properties/publishedTime");
            c.likes = J.str(p, "toolbar/likeCountNotliked");
            c.replies = J.str(p, "toolbar/replyCount");
            c.repliesToken = replies.get(J.str(p, "properties/commentId"));
            if (c.text != null) out.list.add(c);
        }
        for (Object a : J.all(r, "continuationItems")) {
            if (!(a instanceof JSONArray)) continue;
            JSONArray l = (JSONArray) a;
            Object last = l.opt(l.length() - 1);
            Object item = J.at(last, "continuationItemRenderer");
            if (item != null) out.next = J.str(J.find(item, "continuationCommand"), "token");
        }
        return out;
    }

    public static void rate(String videoId, int rating) throws Exception {
        call(Client.TV, rating > 0 ? "like/like" : rating < 0 ? "like/dislike" : "like/removelike",
                new JSONObject().put("target", new JSONObject().put("videoId", videoId)), true);
    }

    public static void subscribe(String channelId, boolean on) throws Exception {
        call(Client.TV, on ? "subscription/subscribe" : "subscription/unsubscribe",
                new JSONObject().put("channelIds", new JSONArray().put(channelId)), true);
    }

    public static void editPlaylist(String playlistId, String videoId, boolean add) throws Exception {
        JSONObject a = add ? new JSONObject().put("action", "ACTION_ADD_VIDEO").put("addedVideoId", videoId)
                : new JSONObject().put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID").put("removedVideoId", videoId);
        JSONObject r = call(Client.TV, "browse/edit_playlist", new JSONObject().put("playlistId", playlistId).put("actions", new JSONArray().put(a)), true);
        if ("STATUS_FAILED".equals(r.optString("status"))) throw new IOException("YouTube refused the change.");
    }

    static void loadAccount() throws Exception {
        JSONObject r = call(Client.TV, "account/accounts_list", new JSONObject().put("accountReadMask",
                new JSONObject().put("returnOwner", true).put("returnBrandAccounts", true)), true);
        for (Object a : J.all(r, "accountItem")) {
            if (!"true".equals(J.str(a, "isSelected")) && Prefs.str("auth_name", null) != null) continue;
            Prefs.put("auth_name", J.text(a, "accountName"));
            Prefs.put("auth_avatar", J.image(J.at(a, "accountPhoto/thumbnails"), 88));
        }
    }

    /** Adds the video to the account's watch history, the way the TV app reports playback. */
    public static void reportWatched(String videoId, long positionMs, long durationMs) throws Exception {
        JSONObject r = call(Client.TV, "player", new JSONObject().put("videoId", videoId), true);
        String start = J.str(r, "playbackTracking/videostatsPlaybackUrl/baseUrl");
        String time = J.str(r, "playbackTracking/videostatsWatchtimeUrl/baseUrl");
        if (start == null || time == null) return;
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        StringBuilder cpn = new StringBuilder();
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        for (int i = 0; i < 16; i++) cpn.append(alphabet.charAt(rnd.nextInt(64)));
        String common = "&ver=2&c=TVHTML5&cpn=" + cpn;
        Map<String, String> h = new HashMap<>();
        h.put("User-Agent", Client.TV.ua);
        h.put("Authorization", "Bearer " + Auth.token());
        Http.get(start.replace("http://", "https://") + common, h);
        String at = String.valueOf(positionMs / 1000);
        Http.get(time.replace("http://", "https://") + common + "&st=0&et=" + at + "&cmt=" + at + "&len=" + durationMs / 1000, h);
    }

    static String shortNumber(long n) {
        if (n < 1000) return String.valueOf(n);
        String[] u = {"K", "M", "B"};
        double d = n; int i = -1;
        while (d >= 1000 && i < 2) { d /= 1000; i++; }
        String s = d < 10 ? String.format(java.util.Locale.US, "%.1f", d) : String.valueOf((long) d);
        return (s.endsWith(".0") ? s.substring(0, s.length() - 2) : s) + u[i];
    }

    private static final Pattern VIDEO = Pattern.compile("(?:youtu\\.be/|[?&]v=|/shorts/|/live/|/embed/|/v/|vnd\\.youtube:(?://)?)([-_A-Za-z0-9]{11})");
    public static String videoId(String url) { Matcher m = VIDEO.matcher(url); return m.find() ? m.group(1) : null; }
    public static String playlistId(String url) { Matcher m = Pattern.compile("[?&]list=([-_A-Za-z0-9]+)").matcher(url); return m.find() ? m.group(1) : null; }
    public static String channelId(String url) { Matcher m = Pattern.compile("/channel/(UC[-_A-Za-z0-9]{22})").matcher(url); return m.find() ? m.group(1) : null; }

    /** Turns /@handle and /c/name links into a channel id. */
    public static String resolve(String url) throws Exception {
        return J.str(J.find(call(Client.WEB, "navigation/resolve_url", new JSONObject().put("url", url), false), "browseEndpoint"), "browseId");
    }
}
