package io.github.cidstech.gingerpipe.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.data.Db;
import io.github.cidstech.gingerpipe.media.DownloadService;
import io.github.cidstech.gingerpipe.yt.Auth;
import io.github.cidstech.gingerpipe.yt.Item;
import io.github.cidstech.gingerpipe.yt.Page;
import io.github.cidstech.gingerpipe.yt.YouTube;

/** The pages reachable from the guide. */
final class Screens {
    private Screens() {}

    static FeedScreen home(MainActivity a) {
        return new FeedScreen(a, "What to Watch", true, false, t -> t == null ? YouTube.home() : YouTube.more(t, Auth.signedIn(), false));
    }
    static FeedScreen browse(MainActivity a, String title, String id) {
        return new FeedScreen(a, title, true, false, t -> t == null ? YouTube.browse(id, null) : YouTube.more(t, false, false));
    }
    static FeedScreen account(MainActivity a, String title, String id) {
        return new FeedScreen(a, title, true, true, t -> t == null ? YouTube.account(id) : YouTube.more(t, true, false));
    }
    static FeedScreen playlist(MainActivity a, final Item p) {
        final boolean mine = Auth.signedIn() && (p.id.equals("WL") || p.id.equals("LL"));
        return new FeedScreen(a, p.title == null ? "Playlist" : p.title, false, true, t -> {
            Page r = t != null ? YouTube.more(t, mine, false) : mine ? YouTube.account("VL" + p.id) : YouTube.browse("VL" + p.id, null);
            if (r.items.isEmpty() && t == null && !mine && Auth.signedIn()) r = YouTube.account("VL" + p.id); // private playlists
            for (Item i : r.items) i.playlistId = p.id;
            r.header = null;
            return r;
        });
    }

    static final String[][] FILTERS = {{"All results", null}, {"Videos", "EgIQAQ=="}, {"Channels", "EgIQAg=="}, {"Playlists", "EgIQAw=="}, {"Live now", "EgJAAQ=="},
            {"Newest first", "CAISAhAB"}, {"Most viewed", "CAMSAhAB"}, {"Uploaded today", "EgQIAhAB"}, {"This week", "EgQIAxAB"}, {"This month", "EgQIBBAB"},
            {"Under 4 minutes", "EgQQARgB"}, {"Over 20 minutes", "EgQQARgC"}, {"With captions", "EgQQASgB"}, {"HD", "EgQQASAB"}};

    static final class Search extends FeedScreen {
        final String query;
        private int filter;
        Search(final MainActivity a, final String q) {
            super(a, q, false, true, null);
            query = q;
            empty = "No results for “" + q + "”.";
            source = t -> t != null ? YouTube.more(t, false, true) : YouTube.search(q, FILTERS[filter][1]);
            bar();
        }
        private void bar() {
            TextView f = Ui.flat(main, "Filter: " + FILTERS[filter][0], Ui.card, Ui.dim, v -> {
                Menus.Choices c = new Menus.Choices();
                for (int i = 0; i < FILTERS.length; i++) { final int n = i; c.add(FILTERS[i][0], i == filter, () -> { filter = n; bar(); refresh(); }); }
                Menus.show(main, "Filter", c, true);
            });
            f.setGravity(Gravity.LEFT);
            setTop(f);
        }
    }

    /** Lists stored on this device. */
    static final class Local extends FeedScreen {
        static final String HISTORY = "\u0000history";
        private final String list;
        Local(MainActivity a, String title, String list, boolean root) {
            super(a, title, root, true, null);
            this.list = list;
            empty = list.equals(HISTORY) ? "Videos you watch will show up here." : "This playlist is empty.\nUse “Add to…” on any video.";
            source = t -> { Page p = new Page(); p.items.addAll(list.equals(HISTORY) ? Db.get().history() : Db.get().list(list)); return p; };
        }
        @Override void shown() { refresh(); }
        void remove(Item i) { if (list.equals(HISTORY)) Db.get().forget(i.id); else Db.get().removeFrom(list, i.id); }
    }

    /** Subscriptions kept on the device, fed by each channel's public RSS. */
    static FeedScreen subscriptions(final MainActivity a) {
        if (Auth.signedIn()) return account(a, "Subscriptions", "FEsubscriptions");
        FeedScreen s = new FeedScreen(a, "Subscriptions", true, false, t -> {
            final List<Item> all = Collections.synchronizedList(new ArrayList<Item>());
            final List<Item> channels = Db.get().subscriptions();
            // A few at a time: this can be a lot of channels on a small device.
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            for (final Item c : channels) pool.execute(() -> { try { all.addAll(YouTube.uploads(c.id, c.title)); } catch (Exception ignored) { } });
            pool.shutdown();
            pool.awaitTermination(60, java.util.concurrent.TimeUnit.SECONDS);
            if (all.isEmpty() && !channels.isEmpty()) throw new java.io.IOException("Couldn't reach YouTube.");
            Page p = new Page();
            List<Item> sorted;
            synchronized (all) { sorted = new ArrayList<>(all); }
            Collections.sort(sorted, (x, y) -> y.info.compareTo(x.info));
            for (Item i : sorted.subList(0, Math.min(120, sorted.size()))) { i.info = ago(i.info); p.items.add(i); }
            return p;
        });
        s.empty = "Subscribe to channels and their new videos appear here.\nThis works without an account.";
        s.action = "Sign in";
        s.onAction = () -> a.startActivity(new Intent(a, SignInActivity.class));
        return s;
    }

    static String ago(String iso) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            long m = Math.max(0, System.currentTimeMillis() - f.parse(iso.substring(0, 19)).getTime()) / 60000;
            long[] size = {525600, 43200, 10080, 1440, 60, 1};
            String[] unit = {"year", "month", "week", "day", "hour", "minute"};
            for (int i = 0; i < size.length; i++) if (m >= size[i]) return m / size[i] + " " + unit[i] + (m / size[i] == 1 ? "" : "s") + " ago";
            return "just now";
        } catch (ParseException | RuntimeException e) { return iso; }
    }

    /** All playlists: the account's page, or the device's lists. */
    static final class Playlists extends Screen {
        private final LinearLayout col;
        Playlists(MainActivity a) { super(a); android.widget.ScrollView s = new android.widget.ScrollView(a); col = Ui.column(a); s.addView(col); addView(s); }
        @Override String title() { return "Playlists"; }
        @Override boolean root() { return true; }
        @Override void shown() { refresh(); }
        @Override void refresh() {
            col.removeAllViews();
            if (Auth.signedIn()) {
                head("Your YouTube account");
                Item liked = new Item(Item.PLAYLIST, "LL", "Liked videos"), later = new Item(Item.PLAYLIST, "WL", "Watch later");
                line(Icons.LIKE, liked.title, "", v -> main.push(playlist(main, liked)), null);
                line(Icons.LATER, later.title, "", v -> main.push(playlist(main, later)), null);
                line(Icons.LIST, "Playlists and library", "", v -> main.push(account(main, "Library", "FEplaylist_aggregation")), null);
            }
            head("On this device");
            for (final String n : Db.get().listNames()) {
                int count = Db.get().list(n).size();
                line(Icons.LIST, n, count + (count == 1 ? " video" : " videos"), v -> main.push(new Local(main, n, n, false)), v -> {
                    new AlertDialog.Builder(main).setMessage("Remove everything in “" + n + "”?").setNegativeButton("Cancel", null).setPositiveButton("Remove", (d, w) -> { Db.get().deleteList(n); refresh(); }).show();
                    return true;
                });
            }
        }
        private void head(String s) { TextView t = Ui.bold(Ui.text(main, s.toUpperCase(), 13, Ui.dim)); t.setPadding(Ui.dp(12), Ui.dp(16), Ui.dp(12), Ui.dp(6)); col.addView(t); }
        private void line(String icon, String title, String sub, View.OnClickListener l, View.OnLongClickListener lng) {
            LinearLayout r = Ui.row(main);
            r.setBackgroundDrawable(Ui.card());
            r.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
            r.setFocusable(true);
            android.widget.ImageView i = new android.widget.ImageView(main);
            i.setImageDrawable(new Icons(icon, Ui.icon, Ui.dp(24)));
            r.addView(i, Ui.lin(Ui.dp(24), Ui.dp(24)));
            TextView t = Ui.text(main, title, 16, Ui.text);
            t.setPadding(Ui.dp(14), 0, 0, 0);
            r.addView(t, Ui.lin(0, Ui.WRAP, 1));
            r.addView(Ui.text(main, sub, 12, Ui.dim));
            r.setOnClickListener(l);
            if (lng != null) r.setOnLongClickListener(lng);
            col.addView(r, Ui.lin(Ui.MATCH, Ui.WRAP));
        }
    }

    static final class Downloads extends Screen {
        private List<Db.Download> items = new ArrayList<>();
        private final BaseAdapter adapter;
        private final TextView empty;
        Downloads(MainActivity a) {
            super(a);
            ListView l = new ListView(a);
            l.setDivider(null);
            l.setCacheColorHint(0);
            l.setItemsCanFocus(true);
            l.setSelector(android.R.color.transparent);
            adapter = new BaseAdapter() {
                @Override public int getCount() { return items.size(); }
                @Override public Object getItem(int p) { return items.get(p); }
                @Override public long getItemId(int p) { return items.get(p).id; }
                @Override public boolean areAllItemsEnabled() { return false; }
                @Override public boolean isEnabled(int p) { return false; }
                @Override public View getView(int p, View v, ViewGroup g) {
                    CardView c = v instanceof CardView ? (CardView) v : new CardView(main, true);
                    final Db.Download d = items.get(p);
                    Item i = item(d);
                    i.info = d.state == Db.Download.DONE ? d.label + (d.path == null ? "" : "  ·  " + Menus.size(new File(d.path).length()))
                            : d.state == Db.Download.FAILED ? "Failed: " + d.error : d.state == Db.Download.RUNNING ? d.label + "  ·  " + d.percent + "%" : "Waiting";
                    i.watchedPercent = d.state == Db.Download.RUNNING ? d.percent : 0;
                    c.bind(i, main, Ui.dp(144));
                    c.setOnClickListener(x -> tap(d));
                    c.setOnLongClickListener(x -> { menu(d); return true; });
                    ((LinearLayout) c.getChildAt(1)).getChildAt(1).setOnClickListener(x -> menu(d));
                    return c;
                }
            };
            l.setAdapter(adapter);
            addView(l);
            empty = Ui.text(a, "No downloads yet.\nTap Download under any video.", 16, Ui.dim);
            empty.setGravity(Gravity.CENTER);
            addView(empty, Ui.frame(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        }
        private static Item item(Db.Download d) { Item i = new Item(Item.VIDEO, d.video, d.title); i.channel = d.channel; i.thumb = d.thumb; return i; }
        private void tap(Db.Download d) {
            if (d.state == Db.Download.FAILED) { retry(d); return; }
            if (d.state != Db.Download.DONE) return;
            if (!new File(d.path).exists()) { Ui.toast("The file was moved or deleted"); return; }
            main.play(item(d), d.path);
        }
        private void retry(Db.Download d) { d.state = Db.Download.QUEUED; Db.get().update(d); DownloadService.kick(main); refresh(); }
        private void menu(final Db.Download d) {
            Menus.Choices c = new Menus.Choices();
            if (d.state == Db.Download.DONE) {
                c.add("Play", () -> tap(d));
                c.add("Remove from list, keep file", () -> DownloadService.remove(d, false));
                c.add("Delete file", () -> DownloadService.remove(d, true));
                c.add("Where is it?", () -> Menus.text(main, "Location", d.path));
            } else {
                if (d.state == Db.Download.FAILED) c.add("Try again", () -> retry(d));
                c.add("Cancel download", () -> DownloadService.remove(d, false));
            }
            c.add("Watch online", () -> main.play(item(d), null));
            Menus.show(main, d.title, c, false);
        }
        @Override String title() { return "Downloads"; }
        @Override boolean root() { return true; }
        @Override void shown() { DownloadService.onChange = this::refresh; refresh(); }
        @Override void hidden() { DownloadService.onChange = null; }
        @Override void refresh() { items = Db.get().downloads(); adapter.notifyDataSetChanged(); empty.setVisibility(items.isEmpty() ? VISIBLE : GONE); }
    }
}
