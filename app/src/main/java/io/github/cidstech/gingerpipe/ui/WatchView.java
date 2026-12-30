package io.github.cidstech.gingerpipe.ui;

import android.content.pm.ActivityInfo;
import android.os.Build;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.data.Db;
import io.github.cidstech.gingerpipe.media.Player;
import io.github.cidstech.gingerpipe.yt.Auth;
import io.github.cidstech.gingerpipe.yt.Item;
import io.github.cidstech.gingerpipe.yt.Watch;
import io.github.cidstech.gingerpipe.yt.YouTube;

/** The watch page, which can shrink into a corner while you browse. */
final class WatchView extends FrameLayout implements Player.Listener {
    static final int HIDDEN = 0, MINI = 1, OPEN = 2;
    private final MainActivity main;
    private final Player player = Player.get();
    private final PlayerView video;
    private LinearLayout shell;
    private LinearLayout info;
    private ListView list;
    private final Grid related;
    private Comments comments;
    private boolean showComments, fullscreen, openDescription;
    private int state = HIDDEN;
    private Watch watch;
    private String offlineFile;
    private final List<Item> back = new ArrayList<>();
    private TextView[] tabs;
    private int generation;

    WatchView(MainActivity a) {
        super(a);
        main = a;
        related = new Grid(a);
        video = new PlayerView(a, this);
        setVisibility(GONE);
    }

    int state() { return state; }
    boolean fullscreen() { return fullscreen && state == OPEN; }

    void open(Item i, String file) {
        if (player.active() && player.item != null && !player.item.id.equals(i.id)) back.add(player.item);
        if (back.size() > 50) back.remove(0);
        load(i, file);
    }

    private void load(final Item i, String file) {
        offlineFile = file;
        watch = null; comments = null; showComments = false; openDescription = false;
        related.set(new ArrayList<Item>());
        player.listen(this);
        player.open(i, file);
        state = OPEN;
        setVisibility(VISIBLE);
        arrange();
        video.show(true);
        if (file != null) return;
        final int gen = ++generation;
        App.bg(() -> YouTube.watch(i.id, i.playlistId), (w, e) -> {
            if (gen != generation || w == null) return;
            show(w);
            if (w.title != null) i.title = w.title;
            if (i.channel == null) i.channel = w.channel;
            if (i.channelId == null) i.channelId = w.channelId;
            if (player.item == i) player.watch = w;
            arrange();
            video.refresh();
        });
    }

    private void show(Watch w) {
        watch = w;
        related.set(w.related.items);
        comments = new Comments(w.commentsToken);
    }

    /** Picks up a session that kept playing while the window was gone. */
    void resume() {
        if (!player.active()) return;
        player.listen(this);
        if (watch == null && player.watch != null) show(player.watch);
        if (state == HIDDEN) { state = OPEN; setVisibility(VISIBLE); arrange(); }
    }

    void close() {
        generation++;
        player.close();
        back.clear();
        state = HIDDEN;
        applyFullscreen(false);
        setVisibility(GONE);
        main.watchChanged();
    }

    void minimize() {
        if (state != OPEN) return;
        if (fullscreen) toggleFullscreen();
        state = MINI;
        arrange();
        main.watchChanged();
    }
    void expand() { if (state == MINI) { state = OPEN; arrange(); video.show(true); main.watchChanged(); } }

    boolean onBack() {
        if (state != OPEN) return false;
        if (video.locked()) { video.hint("Controls locked. Hold the screen to unlock."); return true; }
        if (fullscreen) { toggleFullscreen(); return true; }
        if (Prefs.on("back_minimizes", true)) minimize(); else close();
        return true;
    }

    void setFullscreen(boolean on) {
        fullscreen = on;
        applyFullscreen(on);
        arrange();
    }
    void toggleFullscreen() {
        boolean on = !fullscreen;
        // On phones, full screen means landscape unless the video itself is vertical.
        if (!Ui.tablet(main) && !main.isTv()) {
            boolean tall = player.height > player.width;
            main.setRequestedOrientation(!on ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : tall ? ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            App.uiLater(() -> { if (state != OPEN || !fullscreen) main.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); }, 4000);
        }
        setFullscreen(on);
    }

    private void applyFullscreen(boolean on) {
        if (on) main.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        else {
            main.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            WindowManager.LayoutParams p = main.getWindow().getAttributes();
            if (p.screenBrightness >= 0) { p.screenBrightness = -1; main.getWindow().setAttributes(p); }
        }
        controlsShown(!on);
    }
    void controlsShown(boolean shown) {
        int f = 0;
        if (fullscreen && state == OPEN && !shown) {
            if (Build.VERSION.SDK_INT >= 14) f |= SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            if (Build.VERSION.SDK_INT >= 16) f |= SYSTEM_UI_FLAG_FULLSCREEN;
            if (Build.VERSION.SDK_INT >= 19) f |= SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 16 && fullscreen && state == OPEN) f |= SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | SYSTEM_UI_FLAG_LAYOUT_STABLE | SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (Build.VERSION.SDK_INT >= 14) setSystemUiVisibility(f);
    }

    void onRotate() {
        if (state == OPEN && !Ui.tablet(main) && !main.isTv() && Prefs.on("rotate_fullscreen", true)) {
            boolean land = Ui.landscape(main);
            if (land != fullscreen) { fullscreen = land; applyFullscreen(land); }
        }
        arrange();
    }

    /** Rebuilds the page for the current state, size and orientation. The video view itself is only moved. */
    void arrange() {
        boolean pip = main.inPip();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp == null || state == HIDDEN) return;
        boolean mini = state == MINI && !pip;
        int w = Ui.widthDp(main), h = Ui.heightDp(main);
        if (mini) {
            int mw = Ui.dp(Math.max(160, Math.min(320, Math.min(w, h) * 0.45f)));
            lp.width = mw; lp.height = mw * 9 / 16;
            lp.gravity = Gravity.RIGHT | Gravity.BOTTOM;
            lp.setMargins(0, 0, Ui.dp(10), Ui.dp(10));
        } else {
            lp.width = lp.height = Ui.MATCH;
            lp.setMargins(0, 0, 0, 0);
        }
        setLayoutParams(lp);
        video.setMini(mini || pip);

        int scroll = list == null ? 0 : list.getFirstVisiblePosition();
        boolean full = mini || pip || fullscreen;
        boolean wide = !full && Ui.landscape(main) && w >= 800;
        if (shell == null || !(shell.getTag() instanceof String) || !shell.getTag().equals(full + "," + wide)) {
            // Moving a SurfaceView destroys its surface, so only do it when the structure really changes.
            if (video.getParent() != null) ((ViewGroup) video.getParent()).removeView(video);
            removeAllViews();
            shell = new LinearLayout(main);
            shell.setTag(full + "," + wide);
            shell.setClickable(true);
            shell.setBackgroundColor(full ? 0xff000000 : Ui.bg);
            addView(shell, Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
            list = null;
        }
        while (shell.getChildCount() > 0 && !(shell.getChildCount() == 1 && shell.getChildAt(0) == video)) {
            View last = shell.getChildAt(shell.getChildCount() - 1);
            if (last == video || last.getTag() == "left") break;
            shell.removeView(last);
        }
        if (full) {
            if (video.getParent() == null) shell.addView(video, Ui.lin(Ui.MATCH, Ui.MATCH));
            return;
        }
        buildInfo();
        if (wide) {
            shell.setOrientation(LinearLayout.HORIZONTAL);
            int lw = getResources().getDisplayMetrics().widthPixels * 62 / 100;
            LinearLayout left;
            if (video.getParent() == null) {
                left = Ui.column(main);
                left.setTag("left");
                left.addView(video, Ui.lin(lw, lw * 9 / 16));
                shell.addView(left, Ui.lin(lw, Ui.MATCH));
            } else {
                left = (LinearLayout) video.getParent();
                while (left.getChildCount() > 1) left.removeViewAt(1);
            }
            ScrollView s = new ScrollView(main);
            s.addView(info);
            left.addView(s, Ui.lin(Ui.MATCH, 0, 1));
            newList(false);
            shell.addView(list, Ui.lin(0, Ui.MATCH, 1));
        } else {
            shell.setOrientation(LinearLayout.VERTICAL);
            int pw = getResources().getDisplayMetrics().widthPixels, ph = getResources().getDisplayMetrics().heightPixels;
            int vh = Math.min(pw * 9 / 16, ph * 55 / 100);
            if (player.height > player.width) vh = Math.min(ph * 55 / 100, pw);
            if (video.getParent() == null) shell.addView(video, Ui.lin(Ui.MATCH, vh));
            else { ViewGroup.LayoutParams vp = video.getLayoutParams(); vp.height = vh; video.setLayoutParams(vp); }
            newList(true);
            shell.addView(list, Ui.lin(Ui.MATCH, 0, 1));
        }
        if (scroll > 0 && scroll < list.getCount()) list.setSelection(scroll);
    }

    private void newList(boolean withInfo) {
        list = new ListView(main);
        list.setDivider(null);
        list.setCacheColorHint(0);
        list.setSelector(android.R.color.transparent);
        list.setItemsCanFocus(true);
        list.setFadingEdgeLength(0);
        if (withInfo) list.addHeaderView(info, null, false);
        if (watch != null) list.addHeaderView(tabBar(), null, false);
        related.layout(withInfo ? getResources().getDisplayMetrics().widthPixels : getResources().getDisplayMetrics().widthPixels * 38 / 100, true);
        list.setAdapter(showComments && comments != null ? comments : related);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int n, int total) { if (showComments && comments != null && first + n >= total - 2) comments.more(); }
        });
    }

    private View tabBar() {
        LinearLayout r = new LinearLayout(main);
        r.setBackgroundColor(Ui.card);
        String count = watch.commentCount == null ? "" : " (" + watch.commentCount + ")";
        String[] names = {"Suggestions", "Comments" + count};
        tabs = new TextView[2];
        for (int i = 0; i < 2; i++) {
            if (i == 1 && (watch.commentsToken == null || Prefs.on("hide_comments", false))) continue;
            final boolean c = i == 1;
            tabs[i] = Ui.tab(main, names[i], v -> {
                showComments = c;
                list.setAdapter(c ? comments : related);
                Ui.select(tabs[0], !c);
                if (tabs[1] != null) Ui.select(tabs[1], c);
                if (c) comments.more();
            });
            Ui.select(tabs[i], c == showComments);
            r.addView(tabs[i], Ui.lin(0, Ui.dp(48), 1));
        }
        return r;
    }

    private void buildInfo() {
        info = Ui.column(main);
        final Item i = player.item;
        if (i == null) return;
        LinearLayout c = Ui.column(main);
        c.setBackgroundDrawable(Ui.card());
        c.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(4));
        TextView t = Ui.text(main, i.title, 18, Ui.text);
        c.addView(t);
        String meta = watch == null ? i.info : watch.views;
        if (meta != null) { TextView m = Ui.text(main, meta, 12, Ui.dim); m.setPadding(0, Ui.dp(4), 0, 0); c.addView(m); }

        LinearLayout actions = Ui.row(main);
        if (offlineFile == null) {
            action(actions, Icons.LIKE, watch == null || watch.likes == null ? "Like" : watch.likes, watch != null && watch.rating > 0, v -> rate(1));
            action(actions, Icons.DISLIKE, watch == null || watch.dislikes == null ? "Dislike" : watch.dislikes, watch != null && watch.rating < 0, v -> rate(-1));
            action(actions, Icons.ADD, "Add to", false, v -> Menus.addTo(main, i));
            action(actions, Icons.DOWNLOAD, "Download", false, v -> Menus.download(main, i, player.stream));
        }
        action(actions, Icons.SHARE, "Share", false, v -> Menus.share(main, i));
        c.addView(actions, Ui.lin(Ui.MATCH, Ui.WRAP));
        info.addView(c);

        if (watch != null && watch.channel != null) {
            LinearLayout ch = Ui.row(main);
            ch.setBackgroundDrawable(Ui.card());
            ch.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
            ch.setFocusable(true);
            ImageView av = new ImageView(main);
            ch.addView(av, Ui.lin(Ui.dp(40), Ui.dp(40)));
            Images.avatar(av, watch.channelAvatar, Ui.dp(40));
            LinearLayout w = Ui.column(main);
            w.setPadding(Ui.dp(10), 0, Ui.dp(6), 0);
            w.addView(Ui.lines(Ui.bold(Ui.text(main, watch.channel, 14, Ui.text)), 1));
            if (watch.subscribers != null) w.addView(Ui.lines(Ui.text(main, watch.subscribers, 12, Ui.dim), 1));
            ch.addView(w, Ui.lin(0, Ui.WRAP, 1));
            if (watch.channelId != null) {
                boolean on = watch.accountState ? watch.subscribed : Db.get().subscribed(watch.channelId);
                ch.addView(new FeedScreen.SubscribeButton(main, watch.channelId, watch.channel, watch.channelAvatar, on));
                ch.setOnClickListener(v -> { minimize(); main.push(new FeedScreen.Channel(main, watch.channelId, watch.channel)); });
            }
            info.addView(ch);
        }
        if (watch != null && (watch.description != null && watch.description.length() > 0 || watch.date != null)) {
            LinearLayout about = Ui.column(main);
            about.setBackgroundDrawable(Ui.card());
            about.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(12));
            if (watch.date != null) {
                // YouTube sends either a bare date or a phrase such as "Streamed live on May 1, 2020".
                boolean bare = Character.isDigit(watch.date.charAt(0)) || watch.date.matches("[A-Z][a-z]{2} \\d.*");
                TextView when = Ui.bold(Ui.text(main, (bare ? "Published on " : "") + watch.date, 13, Ui.text));
                when.setPadding(0, 0, 0, Ui.dp(4));
                about.addView(when);
            }
            info.addView(about);
            final TextView d = Ui.text(main, watch.description, 13, Ui.text);
            d.setMaxLines(openDescription ? 1000 : 3);
            if (openDescription) Linkify.addLinks(d, Linkify.WEB_URLS);
            d.setOnClickListener(v -> {
                openDescription = !openDescription;
                d.setMaxLines(openDescription ? 1000 : 3);
                if (openDescription) Linkify.addLinks(d, Linkify.WEB_URLS); else d.setText(watch.description);
            });
            about.addView(d);
        }
        if (watch != null && !watch.chapters.isEmpty()) {
            TextView k = Ui.flat(main, "Chapters (" + watch.chapters.size() + ")", Ui.card, Ui.dim, v -> Menus.chapters(main, watch));
            k.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            info.addView(k);
        }
    }

    private void action(LinearLayout row, String icon, String label, boolean on, View.OnClickListener l) {
        LinearLayout b = Ui.column(main);
        b.setGravity(Gravity.CENTER);
        b.setBackgroundDrawable(Ui.touch(0));
        b.setFocusable(true);
        b.setOnClickListener(l);
        ImageView i = new ImageView(main);
        i.setImageDrawable(new Icons(icon, on ? Ui.RED : Ui.icon, Ui.dp(22)));
        i.setScaleType(ImageView.ScaleType.CENTER);
        b.addView(i, Ui.lin(Ui.MATCH, Ui.dp(34)));
        TextView t = Ui.lines(Ui.text(main, label, 11, on ? Ui.RED : Ui.dim), 1);
        t.setGravity(Gravity.CENTER);
        b.addView(t);
        b.setPadding(0, Ui.dp(4), 0, Ui.dp(8));
        row.addView(b, Ui.lin(0, Ui.WRAP, 1));
    }

    private void rate(int value) {
        if (watch == null) return;
        if (!Auth.signedIn()) { Menus.signInPrompt(main, "Sign in to rate videos."); return; }
        final Watch w = watch;
        final int old = w.rating, next = old == value ? 0 : value;
        w.rating = next;
        arrange();
        App.bg(() -> { YouTube.rate(w.id, next); return null; }, (x, e) -> {
            if (e == null) return;
            w.rating = old;
            if (watch == w) arrange();
            Ui.toast("Couldn't save your rating: " + Player.friendly(e));
        });
    }

    boolean hasPrevious() { return !back.isEmpty(); }
    boolean hasNext() { return upNext() != null; }
    private Item upNext() {
        if (watch == null || player.item == null) return null;
        List<Item> l = watch.related.items;
        // In a playlist, carry on after the current entry; otherwise take the first suggestion.
        for (int i = 0; i < l.size(); i++)
            if (player.item.id.equals(l.get(i).id) && l.get(i).playlistId != null)
                return i + 1 < l.size() && l.get(i + 1).playlistId != null ? l.get(i + 1) : null;
        for (Item i : l) if (i.type == Item.VIDEO && i.playlistId == null && !i.live && !i.isShort) return i;
        return null;
    }
    void next() { Item n = upNext(); if (n != null) { int s = state; open(n, null); keepState(s); } }
    void previous() { if (!back.isEmpty()) { int s = state; load(back.remove(back.size() - 1), null); keepState(s); } }
    private void keepState(int s) { if (s == MINI) { state = MINI; arrange(); } }

    @Override public void onPlayerChanged() { video.refresh(); main.playerChanged(); }
    @Override public void onVideoSize(int w, int h) { video.requestLayout(); video.refresh(); if (h > w && !fullscreen && state == OPEN) arrange(); }
    @Override public void onPlayerMessage(String t) { video.hint(t); }
    @Override public void onFinished() {
        if (Prefs.on("autoplay", true) && upNext() != null) next();
        else if (state == OPEN) video.show(true);
    }
    boolean key(int k) { return state == OPEN && fullscreen && video.key(k); }
    PlayerView video() { return video; }
    void visible(boolean on) { if (on) video.attach(); else video.detach(); }

    private final class Comments extends BaseAdapter {
        private final List<Watch.Comment> all = new ArrayList<>();
        private String token;
        private boolean busy;
        Comments(String token) { this.token = token; }
        void more() {
            if (busy || token == null) return;
            busy = true;
            final String t = token;
            App.bg(() -> YouTube.comments(t), (c, e) -> {
                busy = false;
                token = c == null || t.equals(c.next) ? null : c.next;
                if (c != null) all.addAll(c.list); else Ui.toast(Player.friendly(e));
                notifyDataSetChanged();
            });
        }
        @Override public int getCount() { return all.size() + (token != null || busy ? 1 : 0); }
        @Override public Object getItem(int p) { return p; }
        @Override public long getItemId(int p) { return p; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int p) { return false; }
        @Override public View getView(int p, View old, ViewGroup parent) {
            if (p >= all.size()) { TextView t = Ui.text(main, "Loading comments…", 14, Ui.dim); t.setGravity(Gravity.CENTER); t.setPadding(0, Ui.dp(24), 0, Ui.dp(24)); return t; }
            return Menus.comment(main, all.get(p));
        }
    }
}
