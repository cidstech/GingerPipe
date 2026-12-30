package io.github.cidstech.gingerpipe.yt;

import java.util.ArrayList;
import java.util.List;

/** The page around a video. */
public final class Watch {
    public String id, title, views, date, description, channel, channelId, channelAvatar, subscribers;
    public String likes, dislikes, commentsToken, commentCount;
    public boolean accountState;         // whether rating/subscribed came from the account
    public int rating;                   // -1, 0, 1
    public boolean subscribed;
    public Page related = new Page();
    public final List<Chapter> chapters = new ArrayList<>();

    public static final class Chapter { public String title; public long startMs; }

    public static final class Comment {
        public String author, authorId, avatar, text, when, likes, replies, repliesToken;
        public boolean creator, pinned;
    }
    public static final class Comments {
        public final List<Comment> list = new ArrayList<>();
        public String next, count;
    }
}
