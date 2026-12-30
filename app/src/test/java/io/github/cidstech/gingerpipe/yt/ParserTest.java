package io.github.cidstech.gingerpipe.yt;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class ParserTest {
    @Test public void readsVideosAndDropsAds() throws Exception {
        String v = "{'videoRenderer':{'videoId':'poSFV9_abcw','title':{'runs':[{'text':'Jelly '},{'text':'Bean'}]},'lengthText':{'simpleText':'10:07'},"
                + "'shortViewCountText':{'simpleText':'1M views'},'publishedTimeText':{'simpleText':'14 years ago'}}}";
        Page p = Parser.page(new JSONObject(("{'contents':[" + v + ",{'adSlotRenderer':{'x':" + v.replace("poSFV9_abcw", "advertising") + "}}]}").replace('\'', '"')));
        assertEquals(1, p.items.size());
        Item i = p.items.get(0);
        assertEquals("poSFV9_abcw", i.id);
        assertEquals("Jelly Bean", i.title);
        assertEquals("1M views · 14 years ago", i.info);
        assertEquals("10:07", i.badge);
    }
    @Test public void understandsLinks() {
        for (String u : new String[]{"https://youtu.be/dQw4w9WgXcQ?si=x", "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3", "https://m.youtube.com/watch?app=x&v=dQw4w9WgXcQ",
                "https://youtube.com/shorts/dQw4w9WgXcQ", "vnd.youtube:dQw4w9WgXcQ", "look: https://www.youtube.com/live/dQw4w9WgXcQ"})
            assertEquals(u, "dQw4w9WgXcQ", YouTube.videoId(u));
        assertNull(YouTube.videoId("https://www.youtube.com/@mkbhd"));
        assertEquals("PL123", YouTube.playlistId("https://www.youtube.com/playlist?list=PL123"));
    }
    @Test public void shortensNumbers() {
        assertEquals("999", YouTube.shortNumber(999));
        assertEquals("1K", YouTube.shortNumber(1000));
        assertEquals("524K", YouTube.shortNumber(524606));
        assertEquals("1.2M", YouTube.shortNumber(1234567));
    }
    @Test public void leanJsonMatchesAndDrops() throws Exception {
        JSONObject o = io.github.cidstech.gingerpipe.net.LeanJson.parse(new java.io.StringReader(
                "{ \"a\":[1,-2.5,true,null,{}],\"trackingParams\":{\"x\":[\"\\\"]\"]},\"s\":\"q\\\"\\u00e9\\n\\/\",\"big\":1796630242413843, \"e\":[] }"));
        assertEquals("[1,-2.5,true,null,{}]", o.getJSONArray("a").toString());
        assertFalse(o.has("trackingParams"));
        assertEquals("q\"\u00e9\n/", o.getString("s"));
        assertEquals(1796630242413843L, o.getLong("big"));
        for (String bad : new String[]{"", "{", "{\"a\"", "{\"a\":}", "[1]", "{\"a\":\"x"})
            try { io.github.cidstech.gingerpipe.net.LeanJson.parse(new java.io.StringReader(bad)); fail(bad); } catch (org.json.JSONException expected) { }
    }
}
