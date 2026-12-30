package io.github.cidstech.gingerpipe.yt;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/**
 * Turns any YouTube list response into Items. Rather than hard-coding each page's layout, it walks
 * the tree and picks up every renderer it knows, so layout reshuffles usually don't break it.
 * Advertising renderers are dropped here, before they ever reach a list.
 */
public final class Parser {
    private Parser() {}

    private static final Set<String> SKIP = new HashSet<>(Arrays.asList(
            // ads and promotions
            "adSlotRenderer", "promotedSparklesWebRenderer", "promotedSparklesTextSearchRenderer", "searchPyvRenderer",
            "promotedVideoRenderer", "compactPromotedVideoRenderer", "displayAdRenderer", "inFeedAdLayoutRenderer",
            "adPlacements", "playerAds", "adSlots", "statementBannerRenderer", "brandVideoShelfRenderer",
            "brandVideoSingletonRenderer", "primetimePromoRenderer", "mealbarPromoRenderer", "defaultPromoPanelRenderer",
            "ticketShelfRenderer", "merchandiseShelfRenderer", "tvMastheadRenderer", "adsEngagementPanelContentRenderer",
            // menus and chrome that repeat videos
            "menu", "menuButton", "topbar", "onLongPressCommand", "searchSubMenu", "frameworkUpdates", "overlay",
            "engagementPanels", "playerOverlays", "transportControls", "header", "sidebar", "microformat"));

    public static Page page(JSONObject root) {
        Page p = new Page();
        int[] rank = {0};
        walk(root, p, rank);
        return p;
    }

    private static void walk(Object o, Page p, int[] rank) {
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) walk(a.opt(i), p, rank);
            return;
        }
        if (!(o instanceof JSONObject)) return;
        JSONObject j = (JSONObject) o;
        for (Iterator<String> it = j.keys(); it.hasNext(); ) {
            String k = it.next();
            if (SKIP.contains(k)) continue;
            Object v = j.opt(k);
            JSONObject r = v instanceof JSONObject ? (JSONObject) v : null;
            if (r == null) { if (v instanceof JSONArray && !k.equals("continuations")) walk(v, p, rank); else if (v instanceof JSONArray) tvNext(k, (JSONArray) v, j, p, rank); continue; }
            Item item = null;
            boolean known = true;
            switch (k) {
                case "videoRenderer": case "compactVideoRenderer": case "gridVideoRenderer":
                case "videoCardRenderer": case "playlistVideoRenderer": item = video(r); break;
                case "lockupViewModel": item = lockup(r); break;
                case "shortsLockupViewModel": item = shorts(r); break;
                case "tileRenderer": item = tile(r); break;
                case "channelRenderer": case "gridChannelRenderer": item = channel(r); break;
                case "playlistRenderer": case "gridPlaylistRenderer": case "compactPlaylistRenderer": item = playlist(r); break;
                case "shelfRenderer": case "reelShelfRenderer": case "richShelfRenderer": case "gridShelfViewModel":
                    shelf(r, p, rank); break;
                case "continuationItemRenderer": case "continuationItemViewModel": {
                    Object c = J.find(r, "continuationCommand");
                    String t = J.str(c, "token");
                    if (t == null) t = J.str(J.find(c, "continuationCommand"), "token");
                    if (t != null && rank[0] <= 3) { p.next = t; rank[0] = 3; }
                    break;
                }
                default: known = false;
            }
            if (item != null && item.id != null && item.title != null) p.items.add(item);
            if (!known) walk(r, p, rank);
        }
    }

    /** TV pages nest continuations at every level; the outermost list's one pages the feed. */
    private static void tvNext(String key, JSONArray a, JSONObject owner, Page p, int[] rank) {
        String t = J.str(J.find(a, "nextContinuationData"), "continuation");
        if (t == null) return;
        boolean outer = owner.has("contents") || (owner.has("items") && !owner.has("visibleItemCount"));
        int r = outer ? 2 : 1;
        if (r >= rank[0]) { p.next = t; rank[0] = r; }
    }

    private static void shelf(JSONObject r, Page p, int[] rank) {
        String title = J.text(r, "title");
        if (title == null) title = J.text(r, "headerRenderer/shelfHeaderRenderer/title");
        if (title == null) title = J.text(r, "headerRenderer/shelfHeaderRenderer/avatarLockup/avatarLockupRenderer/title");
        if (title == null) title = J.text(r, "header/sectionHeaderViewModel/headline");
        int at = p.items.size();
        String next = p.next;
        int rk = rank[0];
        for (String k : new String[]{"content", "contents", "items"}) walk(r.opt(k), p, rank);
        // A shelf's own continuation only matters when the page has nothing better.
        if (rk > 0) { p.next = next; rank[0] = rk; } else if (p.next != null) rank[0] = 1;
        if (title != null && title.length() > 0 && p.items.size() > at) p.items.add(at, Item.header(title));
    }

    private static Item video(JSONObject r) {
        Item i = new Item(Item.VIDEO, J.str(r, "videoId"), J.text(r, "title"));
        String[] by = {"longBylineText", "shortBylineText", "ownerText", "bylineText"};
        for (String k : by) if (i.channel == null) {
            i.channel = J.text(r, k);
            i.channelId = J.str(r, k + "/runs/0/navigationEndpoint/browseEndpoint/browseId");
        }
        String views = J.text(r, "shortViewCountText"), age = J.text(r, "publishedTimeText");
        i.info = join(views, age);
        if (i.info == null) i.info = J.text(r, "metadataText");
        if (i.info == null) i.info = J.text(r, "videoInfo");
        i.badge = J.text(r, "lengthText");
        String style = J.str(J.find(r.opt("thumbnailOverlays"), "thumbnailOverlayTimeStatusRenderer"), "style");
        i.live = "LIVE".equals(style) || String.valueOf(r.opt("badges")).contains("BADGE_STYLE_TYPE_LIVE_NOW");
        i.isShort = "SHORTS".equals(style);
        if (i.live) i.badge = "LIVE";
        if ("UPCOMING".equals(style)) i.badge = "UPCOMING";
        i.thumb = J.image(J.at(r, "thumbnail/thumbnails"), 640);
        i.avatar = J.image(J.at(r, "channelThumbnailSupportedRenderers/channelThumbnailWithLinkRenderer/thumbnail/thumbnails"), 88);
        i.watchedPercent = (int) J.num(J.find(r.opt("thumbnailOverlays"), "thumbnailOverlayResumePlaybackRenderer"), "percentDurationWatched");
        return i;
    }

    private static Item channel(JSONObject r) {
        Item i = new Item(Item.CHANNEL, J.str(r, "channelId"), J.text(r, "title"));
        i.thumb = J.image(J.at(r, "thumbnail/thumbnails"), 176);
        // YouTube puts the @handle in subscriberCountText and the subscribers in videoCountText.
        i.info = join(J.text(r, "subscriberCountText"), J.text(r, "videoCountText"));
        i.channelId = i.id;
        return i;
    }

    private static Item playlist(JSONObject r) {
        Item i = new Item(Item.PLAYLIST, J.str(r, "playlistId"), J.text(r, "title"));
        i.thumb = J.image(J.at(r, "thumbnails/0/thumbnails"), 640);
        if (i.thumb == null) i.thumb = J.image(J.at(r, "thumbnail/thumbnails"), 640);
        i.channel = J.text(r, "shortBylineText");
        i.badge = J.str(r, "videoCount");
        if (i.badge == null) i.badge = J.text(r, "videoCountShortText");
        if (i.badge != null) i.badge += " videos";
        return i;
    }

    private static Item lockup(JSONObject r) {
        String type = r.optString("contentType");
        int t = type.endsWith("PLAYLIST") || type.endsWith("PODCAST") || type.endsWith("ALBUM") ? Item.PLAYLIST
                : type.endsWith("CHANNEL") ? Item.CHANNEL
                : type.endsWith("VIDEO") || type.endsWith("SHORT") || type.endsWith("SHORTS") || type.endsWith("EPISODE") ? Item.VIDEO : -1;
        if (t < 0) return null;
        JSONObject m = J.obj(r, "metadata/lockupMetadataViewModel");
        Item i = new Item(t, J.str(r, "contentId"), J.text(m, "title"));
        i.isShort = type.endsWith("SHORT") || type.endsWith("SHORTS");
        Object image = r.opt("contentImage");
        Object sources = J.find(image, "sources");
        i.thumb = J.image(sources, 640);
        JSONArray rows = J.arr(m, "metadata/contentMetadataViewModel/metadataRows");
        boolean hasAvatar = J.at(m, "image/decoratedAvatarViewModel") != null || J.at(m, "image/avatarStackViewModel") != null;
        boolean first = true;
        for (int n = 0; n < rows.length(); n++) {
            JSONArray parts = J.arr(rows.opt(n), "metadataParts");
            for (int q = 0; q < parts.length(); q++) {
                String s = J.text(parts.opt(q), "text");
                String spoken = J.str(parts.opt(q), "accessibilityLabel");
                if (s == null || s.length() == 0) continue;
                // Icons replaced the word "views"; the spoken label still has it.
                if (spoken != null && spoken.endsWith("views") && s.indexOf(' ') < 0) s += " views";
                String cid = J.str(J.find(parts.opt(q), "browseEndpoint"), "browseId");
                boolean isChannel = cid != null && cid.startsWith("UC");
                if (t != Item.CHANNEL && i.channel == null && (isChannel || (first && (hasAvatar || rows.length() > 1)))) { i.channel = s; if (isChannel) i.channelId = cid; }
                else i.info = join(i.info, s);
                first = false;
            }
        }
        if (i.channelId == null && t == Item.VIDEO) {
            String cid = J.str(J.find(m == null ? null : m.opt("image"), "browseEndpoint"), "browseId");
            if (cid != null && cid.startsWith("UC")) i.channelId = cid;
        }
        i.avatar = J.image(J.find(m == null ? null : m.opt("image"), "sources"), 88);
        JSONObject b = (JSONObject) firstObj(image, "thumbnailBadgeViewModel");
        if (b == null) b = (JSONObject) firstObj(image, "thumbnailOverlayBadgeViewModel");
        if (b != null) {
            i.badge = J.text(b, "text");
            i.live = b.optString("badgeStyle").contains("LIVE");
            if (i.live) i.badge = "LIVE";
        }
        Object prog = J.find(image, "startPercent");
        if (prog instanceof Number) i.watchedPercent = ((Number) prog).intValue();
        return i;
    }

    private static Object firstObj(Object o, String key) { Object v = J.find(o, key); return v instanceof JSONObject ? v : null; }

    private static Item shorts(JSONObject r) {
        Object watch = J.find(r.opt("onTap"), "reelWatchEndpoint");
        Item i = new Item(Item.VIDEO, J.str(watch, "videoId"), J.text(r, "overlayMetadata/primaryText"));
        i.info = J.text(r, "overlayMetadata/secondaryText");
        if (i.info == null) i.info = J.text(r, "overlayMetadata/secondRow/metadataParts/0/text");
        i.isShort = true;
        i.badge = "SHORT";
        return i;
    }

    private static Item tile(JSONObject r) {
        String type = r.optString("contentType");
        int t = type.endsWith("VIDEO") || type.endsWith("SHORTS") || type.endsWith("EPISODE") ? Item.VIDEO
                : type.endsWith("PLAYLIST") ? Item.PLAYLIST : type.endsWith("CHANNEL") ? Item.CHANNEL : -1;
        JSONObject sel = r.optJSONObject("onSelectCommand");
        String vid = J.str(J.find(sel, "watchEndpoint"), "videoId");
        if (vid == null) vid = J.str(J.find(sel, "reelWatchEndpoint"), "videoId");
        String browse = J.str(J.find(sel, "browseEndpoint"), "browseId");
        if (t < 0) t = vid != null ? Item.VIDEO : browse != null && browse.startsWith("UC") ? Item.CHANNEL
                : browse != null && browse.startsWith("VL") ? Item.PLAYLIST : -1;
        if (t < 0) return null;
        String id = r.optString("contentId", null);
        if (t == Item.VIDEO && vid != null) id = vid;
        if (t == Item.CHANNEL && browse != null) id = browse;
        if (t == Item.PLAYLIST && id == null) id = browse;
        if (id != null && id.startsWith("VL")) id = id.substring(2);
        Item i = new Item(t, id, J.text(r, "metadata/tileMetadataRenderer/title"));
        i.isShort = type.endsWith("SHORTS");
        JSONObject h = J.obj(r, "header/tileHeaderRenderer");
        i.thumb = J.image(J.at(h, "thumbnail/thumbnails"), 640);
        JSONArray lines = J.arr(r, "metadata/tileMetadataRenderer/lines");
        for (int n = 0; n < lines.length(); n++) {
            StringBuilder b = new StringBuilder();
            JSONArray parts = J.arr(lines.opt(n), "lineRenderer/items");
            for (int q = 0; q < parts.length(); q++) {
                String s = J.text(parts.opt(q), "lineItemRenderer/text");
                if (s != null) b.append("•".equals(s.trim()) ? " · " : s);
            }
            String line = b.toString().trim();
            if (line.length() == 0) continue;
            if (i.channel == null && lines.length() > 1 && n == 0) i.channel = line; else i.info = join(i.info, line);
        }
        Object time = J.find(h, "thumbnailOverlayTimeStatusRenderer");
        i.badge = J.text(time, "text");
        i.live = "LIVE".equals(J.str(time, "style"));
        i.watchedPercent = (int) J.num(J.find(h, "thumbnailOverlayResumePlaybackRenderer"), "percentDurationWatched");
        for (Object be : J.all(r.opt("onLongPressCommand"), "browseEndpoint")) {
            String cid = J.str(be, "browseId");
            if (cid != null && cid.startsWith("UC") && t == Item.VIDEO) { i.channelId = cid; break; }
        }
        return i;
    }

    static String join(String a, String b) {
        if (a == null || a.length() == 0) return b == null || b.length() == 0 ? null : b;
        return b == null || b.length() == 0 ? a : a + " · " + b;
    }
}
