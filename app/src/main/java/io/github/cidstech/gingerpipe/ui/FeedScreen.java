package io.github.cidstech.gingerpipe.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.data.Db;
import io.github.cidstech.gingerpipe.media.Player;
import io.github.cidstech.gingerpipe.yt.Auth;
import io.github.cidstech.gingerpipe.yt.Item;
import io.github.cidstech.gingerpipe.yt.Page;
import io.github.cidstech.gingerpipe.yt.YouTube;

/** Any endless list of videos: home, search results, channels, playlists, history. */
class FeedScreen extends Screen {
    interface Source { Page load(String token) throws Exception; }

    private final String title;
    private final boolean root, compact;
    protected Source source;
    protected final ListView list;
    protected final Grid grid;
    private final LinearLayout head, notice;
    private final TextView message;
    private final TextView retry;
    private final ProgressBar spinner;
    private final View footer;
    private String next;
    private boolean loading, loaded;
    private int generation;
    String empty = "Nothing here yet.";
    String action;            // label of the button on an empty page, e.g. "Sign in"
    Runnable onAction;

    FeedScreen(MainActivity a, String title, boolean root, boolean compact, Source s) {
        super(a);
        this.title = title; this.root = root; this.compact = compact; source = s;
        list = new ListView(a);
        list.setDivider(null);
        list.setCacheColorHint(0);
        list.setSelector(android.R.color.transparent);
        list.setItemsCanFocus(true);
        list.setFadingEdgeLength(0);
        list.setScrollBarStyle(SCROLLBARS_OUTSIDE_OVERLAY);
        head = Ui.column(a);
        list.addHeaderView(head, null, false);
        LinearLayout f = Ui.column(a);
        f.setGravity(Gravity.CENTER);
        ProgressBar more = new ProgressBar(a);
        f.addView(more, Ui.lin(Ui.dp(32), Ui.dp(64)));
        footer = more;
        footer.setVisibility(GONE);
        list.addFooterView(f, null, false);
        grid = new Grid(a);
        list.setAdapter(grid);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) { if (loaded && total > 0 && first + visible >= total - 3) more(); }
        });
        addView(list, Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        spinner = new ProgressBar(a);
        addView(spinner, Ui.frame(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        notice = Ui.column(a);
        notice.setGravity(Gravity.CENTER);
        notice.setPadding(Ui.dp(32), Ui.dp(32), Ui.dp(32), Ui.dp(32));
        message = Ui.text(a, "", 16, Ui.dim);
        message.setGravity(Gravity.CENTER);
        notice.addView(message);
        retry = Ui.flat(a, "Retry", Ui.RED, 0xffffffff, v -> { if (action != null && onAction != null && !failed) onAction.run(); else refresh(); });
        LinearLayout.LayoutParams lp = Ui.lin(Ui.WRAP, Ui.WRAP);
        lp.topMargin = Ui.dp(16);
        notice.addView(retry, lp);
        addView(notice, Ui.frame(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        notice.setVisibility(GONE);
    }
    private boolean failed;

    @Override String title() { return title; }
    @Override boolean root() { return root; }
    @Override void shown() { if (!loaded && !loading) refresh(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        final boolean c = compact && w < Ui.dp(700) || "list".equals(Prefs.str("layout", "cards"));
        post(() -> grid.layout(w - Ui.dp(8), c));
    }

    @Override void refresh() {
        final int gen = ++generation;
        loading = true; loaded = false; next = null; failed = false;
        notice.setVisibility(GONE);
        spinner.setVisibility(VISIBLE);
        App.bg(() -> source.load(null), (p, e) -> {
            if (gen != generation) return;
            loading = false;
            spinner.setVisibility(GONE);
            if (e != null) { failed = true; retry.setText("Retry"); message.setText(Player.friendly(e)); retry.setVisibility(VISIBLE); notice.setVisibility(VISIBLE); grid.set(new java.util.ArrayList<Item>()); return; }
            loaded = true;
            next = p.next;
            if (p.header != null) header(p.header);
            grid.set(p.items);
            list.setSelection(0);
            if (p.items.isEmpty()) {
                if (next != null) { more(); return; }
                message.setText(empty);
                retry.setText(action == null ? "" : action);
                retry.setVisibility(action == null ? GONE : VISIBLE);
                notice.setVisibility(VISIBLE);
            }
        });
    }

    private void more() {
        if (loading || next == null) return;
        loading = true;
        footer.setVisibility(VISIBLE);
        final int gen = generation;
        final String token = next;
        App.bg(() -> source.load(token), (p, e) -> {
            if (gen != generation) return;
            loading = false;
            footer.setVisibility(GONE);
            if (e != null) { next = null; Ui.toast(Player.friendly(e)); return; }
            // Stop if YouTube hands back an empty page or the same token forever.
            next = p.items.isEmpty() || token.equals(p.next) ? null : p.next;
            grid.add(p.items);
        });
    }

    protected View top() { return null; }

    void setTop(View v) { head.removeAllViews(); if (v != null) head.addView(v, Ui.lin(Ui.MATCH, Ui.WRAP)); }

    protected void header(final Page.Header h) { }

    /** A channel: banner, avatar, subscribe button and tabs. */
    static final class Channel extends FeedScreen {
        private final String id;
        private String tab;
        private boolean built;
        Channel(MainActivity a, String id, String name) {
            super(a, name == null ? "Channel" : name, false, false, null);
            this.id = id;
            empty = "This tab is empty.";
            source = t -> t != null ? YouTube.more(t, false, false) : YouTube.browse(id, tab);
        }
        @Override protected void header(final Page.Header h) {
            if (built || h.title == null) return;
            built = true;
            main.setBarTitle(this, h.title);
            LinearLayout c = Ui.column(main);
            c.setBackgroundColor(Ui.card);
            if (h.banner != null) {
                ImageView b = new ImageView(main);
                b.setScaleType(ImageView.ScaleType.CENTER_CROP);
                c.addView(b, Ui.lin(Ui.MATCH, Ui.dp(Ui.tablet(main) ? 140 : 80)));
                Images.load(b, h.banner, null, getWidth(), false);
            }
            LinearLayout r = Ui.row(main);
            r.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
            ImageView av = new ImageView(main);
            r.addView(av, Ui.lin(Ui.dp(56), Ui.dp(56)));
            Images.avatar(av, h.avatar, Ui.dp(56));
            LinearLayout w = Ui.column(main);
            w.setPadding(Ui.dp(12), 0, Ui.dp(8), 0);
            w.addView(Ui.lines(Ui.bold(Ui.text(main, h.title, 18, Ui.text)), 1));
            if (h.subtitle != null) w.addView(Ui.lines(Ui.text(main, h.subtitle, 12, Ui.dim), 2));
            r.addView(w, Ui.lin(0, Ui.WRAP, 1));
            r.addView(new SubscribeButton(main, id, h.title, h.avatar, Db.get().subscribed(id)));
            c.addView(r);
            if (h.description != null && h.description.length() > 0) {
                TextView d = Ui.lines(Ui.text(main, h.description, 12, Ui.dim), 2);
                d.setPadding(Ui.dp(12), 0, Ui.dp(12), Ui.dp(10));
                d.setOnClickListener(v -> Menus.text(main, h.title, h.description));
                c.addView(d);
            }
            LinearLayout tabs = new LinearLayout(main);
            for (final String[] t : h.tabs) {
                if (t[0].matches("(?i)posts|community|store|membership")) continue;
                TextView b = Ui.flat(main, t[0].toUpperCase(), 0, Ui.dim, null);
                b.setOnClickListener(v -> {
                    tab = t[1];
                    for (int i = 0; i < tabs.getChildCount(); i++) ((TextView) tabs.getChildAt(i)).setTextColor(Ui.dim);
                    b.setTextColor(Ui.RED);
                    refresh();
                });
                if (tabs.getChildCount() == 0) b.setTextColor(Ui.RED);
                tabs.addView(b, Ui.lin(Ui.WRAP, Ui.dp(44)));
            }
            HorizontalScrollView s = new HorizontalScrollView(main);
            s.setHorizontalScrollBarEnabled(false);
            s.addView(tabs);
            c.addView(s);
            setTop(c);
        }
    }

    /** Subscribe / Subscribed, backed by the account when signed in and the device otherwise. */
    static final class SubscribeButton extends TextView {
        private boolean on;
        SubscribeButton(final MainActivity a, final String channel, final String name, final String avatar, boolean subscribed) {
            super(a);
            setTextSize(13);
            Ui.bold(this);
            setGravity(Gravity.CENTER);
            setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
            setFocusable(true);
            on = subscribed;
            paint();
            setOnClickListener(v -> {
                on = !on;
                paint();
                if (!Auth.signedIn()) { Db.get().subscribe(channel, name, avatar, on); return; }
                App.bg(() -> { YouTube.subscribe(channel, on); return null; }, (x, e) -> {
                    if (e == null) return;
                    on = !on; paint();
                    Ui.toast("Couldn't update subscription: " + Player.friendly(e));
                });
            });
        }
        void set(boolean v) { on = v; paint(); }
        private void paint() {
            setText(on ? "✓ Subscribed" : "Subscribe");
            setTextColor(on ? Ui.dim : 0xffffffff);
            setBackgroundDrawable(Ui.touch(on ? Ui.bg : Ui.RED));
            setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8)); // old Androids reset it with the background
        }
    }
}
