package io.github.cidstech.gingerpipe.yt;

import java.util.ArrayList;
import java.util.List;

/** One page of a feed and how to get the next. */
public final class Page {
    public final List<Item> items = new ArrayList<>();
    public String next;           // continuation token
    public Header header;         // channels and playlists only

    public static final class Header {
        public String id, title, subtitle, avatar, banner, description;
        public final List<String[]> tabs = new ArrayList<>(); // {title, params}
    }
}
