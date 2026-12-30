package io.github.cidstech.gingerpipe.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.yt.Item;

/** On-device history, subscriptions, playlists, searches and downloads. */
public final class Db extends SQLiteOpenHelper {
    private static Db instance;
    public static synchronized Db get() { if (instance == null) instance = new Db(App.ctx()); return instance; }
    private Db(Context c) { super(c, "gingerpipe.db", null, 1); }

    public static final class Download {
        public static final int QUEUED = 0, RUNNING = 1, DONE = 2, FAILED = 3;
        public long id;
        public String video, title, channel, thumb, path, label, vkey, akey, error;
        public int state, percent;
    }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE history(video TEXT PRIMARY KEY, title TEXT, channel TEXT, channel_id TEXT, thumb TEXT, badge TEXT, at INTEGER, pos INTEGER, len INTEGER)");
        d.execSQL("CREATE TABLE subs(channel TEXT PRIMARY KEY, title TEXT, avatar TEXT)");
        d.execSQL("CREATE TABLE lists(name TEXT, video TEXT, title TEXT, channel TEXT, channel_id TEXT, thumb TEXT, badge TEXT, at INTEGER, PRIMARY KEY(name, video))");
        d.execSQL("CREATE TABLE searches(q TEXT PRIMARY KEY, at INTEGER)");
        d.execSQL("CREATE TABLE downloads(_id INTEGER PRIMARY KEY AUTOINCREMENT, video TEXT, title TEXT, channel TEXT, thumb TEXT, path TEXT, label TEXT, vkey TEXT, akey TEXT, state INTEGER, percent INTEGER, error TEXT)");
    }
    @Override public void onUpgrade(SQLiteDatabase d, int from, int to) { }

    private static ContentValues values(Item i) {
        ContentValues v = new ContentValues();
        v.put("video", i.id); v.put("title", i.title); v.put("channel", i.channel); v.put("channel_id", i.channelId);
        v.put("thumb", i.thumb); v.put("badge", i.badge); v.put("at", System.currentTimeMillis());
        return v;
    }
    private static Item item(Cursor c) {
        Item i = new Item(Item.VIDEO, c.getString(0), c.getString(1));
        i.channel = c.getString(2); i.channelId = c.getString(3); i.thumb = c.getString(4); i.badge = c.getString(5);
        return i;
    }

    // history and resume points
    public void watched(Item i, long pos, long len) {
        if (!Prefs.on("keep_history", true) || i.id == null) return;
        ContentValues v = values(i);
        v.put("pos", pos); v.put("len", len);
        getWritableDatabase().insertWithOnConflict("history", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }
    public long resumeAt(String video) {
        Cursor c = getReadableDatabase().rawQuery("SELECT pos, len FROM history WHERE video=?", new String[]{video});
        try {
            if (!c.moveToFirst()) return 0;
            long p = c.getLong(0), l = c.getLong(1);
            return p > 10000 && p < l * 95 / 100 ? p : 0;
        } finally { c.close(); }
    }
    public List<Item> history() {
        List<Item> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT video,title,channel,channel_id,thumb,badge,pos,len FROM history ORDER BY at DESC LIMIT 500", null);
        try { while (c.moveToNext()) { Item i = item(c); if (c.getLong(7) > 0) i.watchedPercent = (int) (c.getLong(6) * 100 / c.getLong(7)); out.add(i); } } finally { c.close(); }
        return out;
    }
    public void forget(String video) { getWritableDatabase().delete("history", "video=?", new String[]{video}); }
    public void clearHistory() { getWritableDatabase().delete("history", null, null); }

    // subscriptions without an account
    public boolean subscribed(String channel) {
        Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM subs WHERE channel=?", new String[]{String.valueOf(channel)});
        try { return c.moveToFirst(); } finally { c.close(); }
    }
    public void subscribe(String channel, String title, String avatar, boolean on) {
        if (!on) { getWritableDatabase().delete("subs", "channel=?", new String[]{channel}); return; }
        ContentValues v = new ContentValues();
        v.put("channel", channel); v.put("title", title); v.put("avatar", avatar);
        getWritableDatabase().insertWithOnConflict("subs", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }
    public List<Item> subscriptions() {
        List<Item> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT channel,title,avatar FROM subs ORDER BY title COLLATE NOCASE", null);
        try { while (c.moveToNext()) { Item i = new Item(Item.CHANNEL, c.getString(0), c.getString(1)); i.channelId = i.id; i.thumb = c.getString(2); out.add(i); } } finally { c.close(); }
        return out;
    }

    // playlists kept on the device
    public static final String LATER = "Watch later", FAVORITES = "Favorites";
    public void addTo(String list, Item i) { ContentValues v = values(i); v.put("name", list); getWritableDatabase().insertWithOnConflict("lists", null, v, SQLiteDatabase.CONFLICT_REPLACE); }
    public void removeFrom(String list, String video) { getWritableDatabase().delete("lists", "name=? AND video=?", new String[]{list, video}); }
    public void deleteList(String list) { getWritableDatabase().delete("lists", "name=?", new String[]{list}); }
    public List<String> listNames() {
        List<String> out = new ArrayList<>();
        out.add(LATER); out.add(FAVORITES);
        Cursor c = getReadableDatabase().rawQuery("SELECT DISTINCT name FROM lists ORDER BY name", null);
        try { while (c.moveToNext()) if (!out.contains(c.getString(0))) out.add(c.getString(0)); } finally { c.close(); }
        return out;
    }
    public List<Item> list(String name) {
        List<Item> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT video,title,channel,channel_id,thumb,badge FROM lists WHERE name=? ORDER BY at DESC", new String[]{name});
        try { while (c.moveToNext()) out.add(item(c)); } finally { c.close(); }
        return out;
    }

    // search history
    public void searched(String q) {
        if (!Prefs.on("keep_searches", true)) return;
        ContentValues v = new ContentValues();
        v.put("q", q); v.put("at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("searches", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }
    public List<String> searches(String prefix) {
        List<String> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT q FROM searches WHERE substr(q,1,?)=? ORDER BY at DESC LIMIT 8", new String[]{String.valueOf(prefix.length()), prefix});
        // bound numbers arrive as text in rawQuery, which substr() converts back
        try { while (c.moveToNext()) out.add(c.getString(0)); } finally { c.close(); }
        return out;
    }
    public void clearSearches() { getWritableDatabase().delete("searches", null, null); }

    // downloads
    public long enqueue(Download x) {
        ContentValues v = new ContentValues();
        v.put("video", x.video); v.put("title", x.title); v.put("channel", x.channel); v.put("thumb", x.thumb); v.put("path", x.path);
        v.put("label", x.label); v.put("vkey", x.vkey); v.put("akey", x.akey); v.put("state", x.state); v.put("percent", 0);
        return x.id = getWritableDatabase().insert("downloads", null, v);
    }
    public void update(Download x) {
        ContentValues v = new ContentValues();
        v.put("path", x.path); v.put("state", x.state); v.put("percent", x.percent); v.put("error", x.error);
        getWritableDatabase().update("downloads", v, "_id=" + x.id, null);
    }
    public void delete(Download x) { getWritableDatabase().delete("downloads", "_id=" + x.id, null); }
    public List<Download> downloads() {
        List<Download> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT _id,video,title,channel,thumb,path,label,vkey,akey,state,percent,error FROM downloads ORDER BY _id DESC", null);
        try {
            while (c.moveToNext()) {
                Download x = new Download();
                x.id = c.getLong(0); x.video = c.getString(1); x.title = c.getString(2); x.channel = c.getString(3); x.thumb = c.getString(4); x.path = c.getString(5);
                x.label = c.getString(6); x.vkey = c.getString(7); x.akey = c.getString(8); x.state = c.getInt(9); x.percent = c.getInt(10); x.error = c.getString(11);
                out.add(x);
            }
        } finally { c.close(); }
        return out;
    }
}
