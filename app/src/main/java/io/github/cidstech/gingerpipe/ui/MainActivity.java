package io.github.cidstech.gingerpipe.ui;

import android.Manifest;
import android.app.Activity;
import android.app.PictureInPictureParams;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Rational;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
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
import io.github.cidstech.gingerpipe.R;
import io.github.cidstech.gingerpipe.data.Db;
import io.github.cidstech.gingerpipe.media.PlaybackService;
import io.github.cidstech.gingerpipe.media.Player;
import io.github.cidstech.gingerpipe.yt.Auth;
import io.github.cidstech.gingerpipe.yt.Item;
import io.github.cidstech.gingerpipe.yt.YouTube;

/** The one window: action bar, guide, a stack of pages, and the watch page above it all. */
public final class MainActivity extends Activity {
    private FrameLayout root, pages;
    private Drawer drawer;
    private LinearLayout guide, bar;
    private ImageView home;
    private View wordmark;
    private TextView title;
    private EditText field;
    private ListView suggestions;
    private final List<String> suggested = new ArrayList<>();
    private WatchView watch;
    private final List<Screen> stack = new ArrayList<>();
    private Runnable afterPermission;
    private String look;             // settings that need the window rebuilt when they change
    private int suggestGen;

    @Override protected void onCreate(Bundle b) {
        Ui.theme(this);
        super.onCreate(b);
        look = look();
        build();
        push(startScreen());
        if (!handle(getIntent()) && Player.get().active()) watch.resume();
    }

    private static String look() { return Prefs.str("theme", "light") + Prefs.str("layout", "cards") + Auth.signedIn() + Prefs.language() + Prefs.country() + Prefs.on("hide_shorts", false); }

    private Screen startScreen() {
        String s = Prefs.str("start_page", "home");
        return s.equals("subscriptions") ? Screens.subscriptions(this) : s.equals("downloads") ? new Screens.Downloads(this) : Screens.home(this);
    }

    // ---- window -------------------------------------------------------------------------------

    private void build() {
        root = new FrameLayout(this);
        LinearLayout page = Ui.column(this);
        bar = Ui.row(this);
        bar.setBackgroundColor(Ui.bar);
        int size = Ui.dp(Ui.tablet(this) ? 56 : 48);
        home = Ui.button(this, Icons.MENU, Ui.icon, "Guide", v -> { if (stack.size() > 1 || searching()) onBackPressed(); else drawer.toggle(); });
        bar.addView(home, Ui.lin(size, size));
        ImageView w = new ImageView(this);
        w.setImageResource(Prefs.dark() ? R.drawable.wordmark_dark : R.drawable.wordmark);
        w.setScaleType(ImageView.ScaleType.FIT_START);
        w.setAdjustViewBounds(true);
        wordmark = w;
        bar.addView(w, Ui.lin(Ui.WRAP, Ui.dp(26)));
        title = Ui.lines(Ui.text(this, "", 18, Ui.text), 1);
        title.setPadding(Ui.dp(6), 0, 0, 0);
        bar.addView(title, Ui.lin(0, Ui.WRAP, 1));
        field = new EditText(this);
        field.setSingleLine();
        field.setHint("Search YouTube");
        field.setTextSize(16);
        field.setTextColor(Ui.text);
        field.setHintTextColor(Ui.dim);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_AUTO_COMPLETE);
        field.setVisibility(View.GONE);
        field.setOnEditorActionListener((v, id, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            search(field.getText().toString());
            return true;
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { suggest(s.toString()); }
        });
        bar.addView(field, Ui.lin(0, Ui.WRAP, 1));
        bar.addView(Ui.button(this, Icons.SEARCH, Ui.icon, "Search", v -> { if (searching()) search(field.getText().toString()); else openSearch(""); }), Ui.lin(size, size));
        bar.addView(Ui.button(this, Icons.MORE, Ui.icon, "More options", v -> overflow()), Ui.lin(size, size));
        page.addView(bar, Ui.lin(Ui.MATCH, size));
        View line = new View(this);
        line.setBackgroundColor(Ui.barEdge);
        page.addView(line, Ui.lin(Ui.MATCH, Math.max(1, Ui.dp(1))));
        FrameLayout body = new FrameLayout(this);
        pages = new FrameLayout(this);
        body.addView(pages);
        suggestions = new ListView(this);
        suggestions.setBackgroundColor(Ui.card);
        suggestions.setCacheColorHint(Ui.card);
        suggestions.setVisibility(View.GONE);
        suggestions.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return suggested.size(); }
            @Override public Object getItem(int p) { return suggested.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View v, ViewGroup g) {
                TextView t = v instanceof TextView ? (TextView) v : Ui.lines(Ui.text(MainActivity.this, "", 16, Ui.text), 1);
                t.setPadding(Ui.dp(18), Ui.dp(13), Ui.dp(18), Ui.dp(13));
                t.setText(suggested.get(p));
                return t;
            }
        });
        suggestions.setOnItemClickListener((l, v, p, id) -> search(suggested.get(p)));
        body.addView(suggestions);
        page.addView(body, Ui.lin(Ui.MATCH, 0, 1));

        guide = Ui.column(this);
        ScrollView gs = new ScrollView(this);
        gs.setBackgroundColor(Ui.GUIDE);
        gs.setVerticalScrollBarEnabled(false);
        gs.addView(guide);
        drawer = new Drawer(this, page, gs);
        root.addView(drawer);
        watch = new WatchView(this);
        root.addView(watch, Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.RIGHT | Gravity.BOTTOM));
        setContentView(root);
        fillGuide();
    }

    private void fillGuide() {
        guide.removeAllViews();
        LinearLayout who = Ui.row(this);
        who.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
        who.setBackgroundDrawable(Ui.touch(0xff1f1f1f));
        who.setFocusable(true);
        ImageView av = new ImageView(this);
        av.setImageDrawable(new Icons(Icons.PERSON, 0xffaaaaaa, Ui.dp(36)));
        who.addView(av, Ui.lin(Ui.dp(36), Ui.dp(36)));
        if (Auth.signedIn() && Auth.avatar() != null) Images.avatar(av, Auth.avatar(), Ui.dp(36));
        TextView n = Ui.lines(Ui.bold(Ui.text(this, Auth.signedIn() ? Auth.name() : "Sign in", 16, 0xffffffff)), 1);
        n.setPadding(Ui.dp(12), 0, 0, 0);
        who.addView(n, Ui.lin(0, Ui.WRAP, 1));
        who.setOnClickListener(v -> { drawer.close(); if (Auth.signedIn()) accountMenu(); else startActivity(new Intent(this, SignInActivity.class)); });
        guide.addView(who);
        entry(Icons.HOME, "What to Watch", () -> Screens.home(this));
        entry(Icons.SUBS, "Subscriptions", () -> Screens.subscriptions(this));
        entry(Icons.HISTORY, "History", () -> Auth.signedIn() && Prefs.on("sync_history", true) ? Screens.account(this, "History", "FEhistory") : new Screens.Local(this, "History", Screens.Local.HISTORY, true));
        entry(Icons.LIST, "Playlists", () -> new Screens.Playlists(this));
        entry(Icons.DOWNLOAD, "Downloads", () -> new Screens.Downloads(this));
        section("Best of YouTube");
        entry(Icons.MUSIC, "Music", () -> Screens.browse(this, "Music", YouTube.MUSIC));
        entry(Icons.GAME, "Gaming", () -> Screens.browse(this, "Gaming", YouTube.GAMING));
        entry(Icons.NEWS, "News", () -> Screens.browse(this, "News", YouTube.NEWS));
        entry(Icons.SPORT, "Sports", () -> Screens.browse(this, "Sports", YouTube.SPORTS));
        entry(Icons.LIVE, "Live", () -> Screens.browse(this, "Live", YouTube.LIVE));
        section("GingerPipe");
        LinearLayout set = line(Icons.GEAR, "Settings");
        set.setOnClickListener(v -> { drawer.close(); startActivity(new Intent(this, SettingsActivity.class)); });
    }
    private interface Make { Screen screen(); }
    private void section(String s) {
        TextView t = Ui.bold(Ui.text(this, s.toUpperCase(), 11, 0xff8a8a8a));
        t.setPadding(Ui.dp(16), Ui.dp(16), 0, Ui.dp(6));
        guide.addView(t);
    }
    private LinearLayout line(String icon, String label) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(16), Ui.dp(11), Ui.dp(10), Ui.dp(11));
        r.setBackgroundDrawable(Ui.touch(0));
        r.setFocusable(true);
        ImageView i = new ImageView(this);
        i.setImageDrawable(new Icons(icon, 0xffbbbbbb, Ui.dp(22)));
        r.addView(i, Ui.lin(Ui.dp(22), Ui.dp(22)));
        TextView t = Ui.lines(Ui.text(this, label, 15, 0xffeeeeee), 1);
        t.setPadding(Ui.dp(16), 0, 0, 0);
        r.addView(t);
        guide.addView(r, Ui.lin(Ui.MATCH, Ui.WRAP));
        return r;
    }
    private void entry(String icon, final String label, final Make m) {
        final LinearLayout r = line(icon, label);
        r.setTag(label);
        r.setOnClickListener(v -> { drawer.close(); closeSearch(); if (watch.state() == WatchView.OPEN) watch.minimize(); reset(m.screen()); });
    }

    private void accountMenu() {
        Menus.show(this, Auth.name(), new Menus.Choices().add("Sign out", () -> App.bg(() -> { Auth.revoke(); return null; }, (x, e) -> rebuild())), false);
    }

    private void overflow() {
        Menus.Choices c = new Menus.Choices();
        c.add("Refresh", () -> current().refresh());
        c.add("Open link…", () -> {
            final EditText t = new EditText(this);
            t.setSingleLine();
            t.setHint("https://youtu.be/…");
            new android.app.AlertDialog.Builder(this).setTitle("Open link").setView(t).setNegativeButton("Cancel", null).setPositiveButton("Open", (d, w) -> link(t.getText().toString())).show();
        });
        c.add("Settings", () -> startActivity(new Intent(this, SettingsActivity.class)));
        Menus.show(this, "GingerPipe", c, false);
    }

    // ---- pages --------------------------------------------------------------------------------

    Screen current() { return stack.get(stack.size() - 1); }

    private void reset(Screen s) {
        for (Screen o : stack) o.hidden();
        stack.clear();
        push(s);
    }
    void push(Screen s) {
        if (!stack.isEmpty()) current().hidden();
        if (watch.state() == WatchView.OPEN) watch.minimize(); // never open a page behind the video
        stack.add(s);
        if (stack.size() > 12) stack.remove(1);
        display();
    }
    private void display() {
        pages.removeAllViews();
        pages.addView(current(), Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        current().shown();
        paintBar();
    }
    void setBarTitle(Screen s, String t) { if (current() == s) title.setText(t); }
    private void paintBar() {
        boolean s = searching(), deep = stack.size() > 1 || s;
        home.setImageDrawable(new Icons(deep ? Icons.BACK : Icons.MENU, Ui.icon, Ui.dp(24)));
        home.setContentDescription(deep ? "Back" : "Guide");
        home.setVisibility(drawer.fixed() && !deep ? View.GONE : View.VISIBLE);
        boolean brand = !s && stack.size() == 1 && current().title().equals("What to Watch");
        wordmark.setVisibility(brand ? View.VISIBLE : View.GONE);
        title.setText(brand ? "" : current().title());
        title.setVisibility(s ? View.GONE : View.VISIBLE);
        for (int i = 0; i < guide.getChildCount(); i++) {
            View v = guide.getChildAt(i);
            if (v.getTag() instanceof String) v.setBackgroundDrawable(Ui.touch(v.getTag().equals(stack.get(0).title()) ? Ui.RED : 0));
        }
    }

    void open(Item i) {
        hideKeyboard();
        if (i.type == Item.VIDEO) play(i, null);
        else if (i.type == Item.CHANNEL) push(new FeedScreen.Channel(this, i.id, i.title));
        else push(Screens.playlist(this, i));
    }
    void play(Item i, String file) { hideKeyboard(); watch.open(i, file); }
    void watchChanged() { }
    void playerChanged() { }

    // ---- search -------------------------------------------------------------------------------

    private boolean searching() { return field.getVisibility() == View.VISIBLE; }
    private void openSearch(String q) {
        field.setVisibility(View.VISIBLE);
        field.setText(q);
        field.setSelection(q.length());
        field.requestFocus();
        paintBar();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(field, 0);
        suggest(q);
    }
    private void closeSearch() {
        if (!searching()) return;
        hideKeyboard();
        suggestGen++;
        field.setVisibility(View.GONE);
        suggestions.setVisibility(View.GONE);
        paintBar();
    }
    private void hideKeyboard() { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(field.getWindowToken(), 0); }
    private void suggest(final String q) {
        if (!searching()) return;
        final int gen = ++suggestGen;
        suggestions.setVisibility(View.VISIBLE);
        showSuggestions(Db.get().searches(q));
        if (q.trim().length() == 0 || !Prefs.on("suggestions", true)) return;
        App.uiLater(() -> {
            if (gen != suggestGen) return;
            App.bg(() -> YouTube.suggest(q), (l, e) -> {
                if (gen != suggestGen || l == null) return;
                List<String> all = new ArrayList<>(Db.get().searches(q));
                while (all.size() > 3) all.remove(all.size() - 1);
                for (String s : l) if (!all.contains(s)) all.add(s);
                showSuggestions(all);
            });
        }, 200);
    }
    private void showSuggestions(List<String> l) { suggested.clear(); suggested.addAll(l); ((BaseAdapter) suggestions.getAdapter()).notifyDataSetChanged(); }
    private void search(String q) {
        q = q.trim();
        if (q.length() == 0) return;
        closeSearch();
        if (q.contains("youtube.com/") || q.contains("youtu.be/")) { link(q); return; }
        Db.get().searched(q);
        push(new Screens.Search(this, q));
    }

    // ---- links and intents --------------------------------------------------------------------

    private boolean handle(Intent i) {
        if (i == null || i.getAction() == null) return false;
        String a = i.getAction();
        if (Intent.ACTION_VIEW.equals(a) && i.getDataString() != null) { link(i.getDataString()); return true; }
        if (Intent.ACTION_SEND.equals(a) && i.getStringExtra(Intent.EXTRA_TEXT) != null) { link(i.getStringExtra(Intent.EXTRA_TEXT)); return true; }
        if (Intent.ACTION_SEARCH.equals(a) && i.getStringExtra("query") != null) { search(i.getStringExtra("query")); return true; }
        if ("downloads".equals(a)) { if (watch.state() == WatchView.OPEN) watch.minimize(); reset(new Screens.Downloads(this)); return true; }
        if ("resume".equals(a) && Player.get().active()) { watch.resume(); watch.expand(); return true; }
        return false;
    }

    private void link(final String url) {
        String v = YouTube.videoId(url), p = YouTube.playlistId(url), c = YouTube.channelId(url);
        if (v != null) { Item i = new Item(Item.VIDEO, v, null); i.playlistId = p; play(i, null); }
        else if (p != null) push(Screens.playlist(this, new Item(Item.PLAYLIST, p, null)));
        else if (c != null) push(new FeedScreen.Channel(this, c, null));
        else if (url.contains("youtube.com/")) App.bg(() -> YouTube.resolve(url.trim()), (id, e) -> {
            if (id != null && id.startsWith("UC")) push(new FeedScreen.Channel(this, id, null)); else Ui.toast("That link isn't supported");
        });
        else Ui.toast("That doesn't look like a YouTube link");
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handle(i); }

    // ---- lifecycle ----------------------------------------------------------------------------

    private void rebuild() {
        Ui.theme(this);
        look = look();
        for (Screen s : stack) s.hidden();
        stack.clear();
        watch.visible(false);
        build();
        watch.visible(true);
        push(startScreen());
        if (Player.get().active()) watch.resume();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!look.equals(look())) rebuild();
        PlaybackService.stop(this);
        watch.visible(true);
    }

    private boolean mayPip() { return Build.VERSION.SDK_INT >= 26 && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE); }
    private String leave() {
        String s = Prefs.str("leave_action", "auto");
        return s.equals("auto") || s.equals("pip") && !mayPip() ? mayPip() ? "pip" : "audio" : s;
    }
    boolean inPip() { return Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode(); }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        Player p = Player.get();
        if (Build.VERSION.SDK_INT < 26 || !p.playing() || !leave().equals("pip") || watch.state() == WatchView.HIDDEN) return;
        int w = Math.max(1, p.width), h = Math.max(1, p.height);
        double r = Math.max(0.42, Math.min(2.38, w / (double) h)); // limits Android puts on the window's shape
        try { enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational((int) (r * 1000), 1000)).build()); } catch (RuntimeException ignored) { }
    }
    @Override public void onPictureInPictureModeChanged(boolean in, Configuration c) { super.onPictureInPictureModeChanged(in, c); watch.arrange(); }

    @Override protected void onPause() {
        super.onPause();
        Player p = Player.get();
        // In picture-in-picture the activity is paused but still visible.
        if (!p.playing() || inPip()) return;
        if (leave().equals("pause") && !isFinishing()) p.play(false);
        else if (!isFinishing()) PlaybackService.begin(this);
    }
    @Override protected void onStop() {
        super.onStop();
        watch.visible(false);
        // Reached when a picture-in-picture window is dismissed.
        Player p = Player.get();
        if (Build.VERSION.SDK_INT >= 26 && p.playing() && leave().equals("pip") && !((android.os.PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) return;
        if (Build.VERSION.SDK_INT >= 26 && p.playing() && leave().equals("pip")) { p.play(false); PlaybackService.stop(this); }
    }
    @Override protected void onDestroy() {
        super.onDestroy();
        if (isFinishing()) Player.get().close();
        Player.get().listen(null);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        watch.onRotate();
        root.post(this::paintBar);
    }

    @Override public void onBackPressed() {
        if (searching()) { closeSearch(); return; }
        if (drawer.isOpen()) { drawer.close(); return; }
        if (watch.onBack()) return;
        if (stack.size() > 1) { current().hidden(); stack.remove(stack.size() - 1); display(); return; }
        if (watch.state() == WatchView.MINI) { watch.close(); return; }
        super.onBackPressed();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        Player p = Player.get();
        if (e.getAction() == KeyEvent.ACTION_DOWN && p.active()) {
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_HEADSETHOOK) { p.toggle(); return true; }
            if (k == 126) { p.play(true); return true; }        // KEYCODE_MEDIA_PLAY, API 11
            if (k == 127 || k == KeyEvent.KEYCODE_MEDIA_STOP) { p.play(false); return true; }
            if (k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) { p.seek(p.position() + 10000); return true; }
            if (k == KeyEvent.KEYCODE_MEDIA_REWIND) { p.seek(p.position() - 10000); return true; }
            if (k == KeyEvent.KEYCODE_MEDIA_NEXT) { watch.next(); return true; }
            if (k == KeyEvent.KEYCODE_MEDIA_PREVIOUS) { watch.previous(); return true; }
        }
        if (k != KeyEvent.KEYCODE_BACK && watch.key(k)) return true;
        return super.dispatchKeyEvent(e);
    }
    @Override public boolean onKeyUp(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_MENU) { overflow(); return true; }
        if (k == KeyEvent.KEYCODE_SEARCH) { openSearch(""); return true; }
        return super.onKeyUp(k, e);
    }

    boolean isTv() { return ((UiModeManager) getSystemService(Context.UI_MODE_SERVICE)).getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION; }

    // ---- storage permission -------------------------------------------------------------------

    /** True if files can be saved now; otherwise asks and runs the callback if granted. */
    boolean canStore(Runnable then) {
        if (Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true;
        afterPermission = then;
        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        return false;
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED && afterPermission != null) afterPermission.run();
        else Ui.toast("Downloads need storage access");
        afterPermission = null;
    }
}
