package io.github.cidstech.gingerpipe.yt;

/** One thing in a list: a video, a channel, a playlist, or a section heading. */
public final class Item {
    public static final int VIDEO = 0, CHANNEL = 1, PLAYLIST = 2, HEADER = 3;

    public int type;
    public String id;
    public String title;
    public String channel;
    public String channelId;
    public String info;        // "1.2M views · 3 days ago"
    public String badge;       // duration, LIVE, or a playlist's video count
    public String thumb;
    public String avatar;
    public String playlistId;  // the playlist this video was listed in
    public boolean live, isShort;
    public int watchedPercent;

    public Item(int type, String id, String title) { this.type = type; this.id = id; this.title = title; }
    public static Item header(String title) { return new Item(HEADER, null, title); }
}
