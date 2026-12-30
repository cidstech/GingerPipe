package io.github.cidstech.gingerpipe.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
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
import io.github.cidstech.gingerpipe.media.Codecs;
import io.github.cidstech.gingerpipe.media.DownloadService;
import io.github.cidstech.gingerpipe.media.Mux;
import io.github.cidstech.gingerpipe.media.Player;
import io.github.cidstech.gingerpipe.yt.Auth;
import io.github.cidstech.gingerpipe.yt.Item;
import io.github.cidstech.gingerpipe.yt.Stream;
import io.github.cidstech.gingerpipe.yt.Watch;
import io.github.cidstech.gingerpipe.yt.YouTube;

/** Every pop-up in the app. */
final class Menus {
    private Menus() {}

    static final class Choices {
        final List<String> names = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        int checked = -1;
        Choices add(String n, Runnable r) { names.add(n); acts.add(r); return this; }
        Choices add(String n, boolean on, Runnable r) { if (on) checked = names.size(); return add(n, r); }
    }

    static void show(MainActivity a, String title, final Choices c, boolean radio) {
        if (a.isFinishing()) return;
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(title);
        String[] n = c.names.toArray(new String[0]);
        if (radio) b.setSingleChoiceItems(n, c.checked, (d, i) -> { d.dismiss(); c.acts.get(i).run(); });
        else b.setItems(n, (d, i) -> c.acts.get(i).run());
        b.show();
    }

    /** A dropdown under the button that opened it, or a dialog before Android 3.0. */
    static void popup(MainActivity a, View anchor, String title, Choices c) {
        if (a.isFinishing()) return;
        if (android.os.Build.VERSION.SDK_INT < 11) show(a, title, c, false);
        else Dropdown.show(a, anchor, c);
    }
    @android.annotation.TargetApi(11)
    private static final class Dropdown {
        static void show(MainActivity a, View anchor, final Choices c) {
            android.widget.PopupMenu m = new android.widget.PopupMenu(a, anchor);
            for (int i = 0; i < c.names.size(); i++) m.getMenu().add(0, i, i, c.names.get(i));
            m.setOnMenuItemClickListener(item -> { c.acts.get(item.getItemId()).run(); return true; });
            m.show();
        }
    }

    static void text(MainActivity a, String title, String body) {
        TextView t = new TextView(a);
        t.setText(body);
        t.setTextSize(14);
        t.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        ScrollView s = new ScrollView(a);
        s.addView(t);
        new AlertDialog.Builder(a).setTitle(title).setView(s).setPositiveButton("Close", null).show();
    }

    static void signInPrompt(final MainActivity a, String why) {
        new AlertDialog.Builder(a).setMessage(why).setPositiveButton("Sign in", (d, w) -> a.startActivity(new Intent(a, SignInActivity.class)))
                .setNegativeButton("Not now", null).show();
    }

    static void item(final MainActivity a, final Item i, View anchor) {
        Choices c = new Choices();
        if (i.type == Item.VIDEO) {
            c.add("Add to…", () -> addTo(a, i));
            c.add("Download", () -> download(a, i, null));
        }
        if (i.type != Item.CHANNEL && i.channelId != null) c.add("Go to channel", () -> a.push(new FeedScreen.Channel(a, i.channelId, i.channel)));
        c.add("Share", () -> share(a, i));
        final Screen s = a.current();
        if (s instanceof Screens.Local && i.type == Item.VIDEO) c.add("Remove from this list", () -> { ((Screens.Local) s).remove(i); s.refresh(); });
        popup(a, anchor, i.title, c);
    }

    static void share(MainActivity a, Item i) {
        String url = i.type == Item.VIDEO ? "https://youtu.be/" + i.id : i.type == Item.CHANNEL ? "https://www.youtube.com/channel/" + i.id : "https://www.youtube.com/playlist?list=" + i.id;
        a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, i.title).putExtra(Intent.EXTRA_TEXT, url), "Share"));
    }

    static void addTo(final MainActivity a, final Item i) {
        Choices c = new Choices();
        if (Auth.signedIn()) c.add("Watch later (YouTube account)", () -> App.bg(() -> { YouTube.editPlaylist("WL", i.id, true); return null; },
                (x, e) -> Ui.toast(e == null ? "Added to Watch later" : "Couldn't add: " + Player.friendly(e))));
        for (final String n : Db.get().listNames()) c.add(n + (Auth.signedIn() ? " (this device)" : ""), () -> { Db.get().addTo(n, i); Ui.toast("Added to " + n); });
        c.add("New playlist…", () -> {
            final EditText t = new EditText(a);
            t.setSingleLine();
            t.setHint("Name");
            new AlertDialog.Builder(a).setTitle("New playlist").setView(t).setNegativeButton("Cancel", null).setPositiveButton("Create", (d, w) -> {
                String n = t.getText().toString().trim();
                if (n.length() > 0) { Db.get().addTo(n, i); Ui.toast("Added to " + n); }
            }).show();
        });
        show(a, "Add to", c, false);
    }

    static void download(final MainActivity a, final Item i, final Stream ready) {
        if (!a.canStore(() -> download(a, i, ready))) return;
        if (ready != null && ready.file != null) return;
        if (ready != null) { quality(a, i, ready); return; }
        Ui.toast("Checking available qualities…");
        App.bg(() -> YouTube.stream(i.id, false), (s, e) -> { if (e != null) Ui.toast(Player.friendly(e)); else quality(a, i, s); });
    }

    private static void quality(final MainActivity a, final Item i, final Stream s) {
        if (s.live) { Ui.toast("Live streams can't be downloaded"); return; }
        if (i.title == null) i.title = s.title;
        final List<Stream.Fmt> tracks = s.audioTracks();
        if (!tracks.isEmpty()) {
            Choices c = new Choices();
            for (final Stream.Fmt t : tracks) c.add(t.trackName, () -> formats(a, i, s, t.trackId));
            show(a, "Audio track", c, false);
        } else formats(a, i, s, null);
    }

    private static void formats(final MainActivity a, final Item i, Stream s, final String track) {
        Choices c = new Choices();
        List<Codecs.Choice> l = new ArrayList<>();
        if (Prefs.systemPlayer()) for (Stream.Fmt f : s.video) {
            // These versions have no decoder list, so offer H.264 only.
            if (!f.codecs.startsWith("avc1") || f.quality() > 720 || f.fps > 32) continue;
            Codecs.Choice x = new Codecs.Choice();
            x.fmt = f; x.quality = f.quality(); x.label = f.quality() + "p"; x.smooth = true;
            l.add(x);
        } else l = Codecs.choices(s);
        for (final Codecs.Choice q : l) {
            Stream.Fmt au = Mux.bestAudio(s, q.fmt.mp4(), track, false);
            if (au == null) continue;
            c.add(q.label + " " + (q.fmt.mp4() ? "MP4" : "WebM") + " (" + size(q.fmt.size + au.size) + ")", () -> start(a, i, q.fmt, q.label, track));
        }
        Stream.Fmt au = Mux.bestAudio(s, true, track, false);
        if (au != null) c.add("Audio only M4A (" + size(au.size) + ")", () -> start(a, i, null, "Audio only", track));
        show(a, "Download", c, false);
    }
    private static void start(MainActivity a, Item i, Stream.Fmt f, String label, String track) {
        DownloadService.add(a, i, f, label, track);
        Ui.toast("Added to downloads");
    }
    static String size(long b) { return b > 1 << 30 ? String.format(java.util.Locale.US, "%.1f GB", b / 1073741824.0) : Math.max(1, b >> 20) + " MB"; }

    static void player(final MainActivity a) {
        final Player p = Player.get();
        if (p.stream == null) return;
        Choices c = new Choices();
        String cur = p.currentQuality();
        if (!p.choices.isEmpty()) c.add("Quality: " + (p.choice == null ? "Auto" + (cur == null ? "" : " (" + cur + ")") : p.choice.label), () -> qualities(a));
        else if (p.systemEngine()) c.add("Quality: 360p", () -> text(a, "Quality", "The system player only supports 360p. Higher qualities need Android 4.1."));
        if (!p.stream.audioTracks().isEmpty() && !p.systemEngine()) c.add("Audio track", () -> audio(a));
        if (!p.systemEngine() || android.os.Build.VERSION.SDK_INT >= 23) c.add("Speed: " + (p.speed == 1 ? "Normal" : trim(p.speed) + "x"), () -> speed(a));
        if (!p.stream.captions.isEmpty()) c.add("Captions", () -> captions(a));
        c.add(p.loop ? "Loop: On" : "Loop: Off", () -> { p.loop = !p.loop; Ui.toast(p.loop ? "Looping this video" : "Loop off"); });
        c.add("Sleep timer" + (p.sleepAt > 0 ? ": " + Ui.clock(p.sleepAt - System.currentTimeMillis()) : p.sleepAtEnd ? ": End of video" : ""), () -> sleep(a));
        c.add("Stats", () -> stats(a));
        show(a, "Player", c, false);
    }
    static String trim(float f) { return f == (int) f ? String.valueOf((int) f) : String.valueOf(f); }

    private static void qualities(MainActivity a) {
        final Player p = Player.get();
        Choices c = new Choices();
        c.add("Auto", p.choice == null, () -> p.setQuality(null));
        for (final Codecs.Choice q : p.choices) c.add(q.label + (q.smooth ? "" : " (software)"), p.choice != null && p.choice.label.equals(q.label), () -> p.setQuality(q));
        show(a, "Quality", c, true);
    }
    private static void audio(MainActivity a) {
        final Player p = Player.get();
        Choices c = new Choices();
        for (final Stream.Fmt f : p.stream.audioTracks()) c.add(f.trackName, f.trackId.equals(p.audioTrack), () -> p.setAudio(f.trackId));
        show(a, "Audio track", c, true);
    }
    private static void speed(MainActivity a) {
        final Player p = Player.get();
        Choices c = new Choices();
        for (final float s : new float[]{0.25f, 0.5f, 0.75f, 1, 1.25f, 1.5f, 1.75f, 2, 2.5f, 3}) c.add(s == 1 ? "Normal" : trim(s) + "x", p.speed == s, () -> p.setSpeed(s));
        show(a, "Speed", c, true);
    }
    static void captions(final MainActivity a) {
        final Player p = Player.get();
        if (p.stream == null) return;
        Choices c = new Choices();
        c.add("Off", p.captionTrack == null, () -> p.caption(null, null));
        for (final Stream.Caption k : p.stream.captions) c.add(k.name + (k.auto && !k.name.contains("(") ? " (automatic)" : ""), p.captionTrack == k, () -> p.caption(k, null));
        for (final Stream.Caption k : p.stream.captions) if (k.translatable) {
            final String lang = Prefs.language();
            c.add("Translate " + k.name + " to " + new java.util.Locale(lang).getDisplayLanguage(), () -> p.caption(k, lang));
            break;
        }
        show(a, "Captions", c, true);
    }
    private static void sleep(MainActivity a) {
        final Player p = Player.get();
        Choices c = new Choices();
        c.add("Off", () -> { p.sleepAt = 0; p.sleepAtEnd = false; });
        for (final int m : new int[]{10, 20, 30, 45, 60, 90}) c.add(m + " minutes", () -> { p.sleepAtEnd = false; p.sleepAt = System.currentTimeMillis() + m * 60000L; });
        c.add("End of this video", () -> { p.sleepAt = 0; p.sleepAtEnd = true; });
        show(a, "Sleep timer", c, false);
    }
    private static void stats(MainActivity a) {
        Player p = Player.get();
        StringBuilder b = new StringBuilder("Video: " + p.stream.id + "\nPlayer: " + (p.systemEngine() ? "Android system player" : "ExoPlayer") + "\nShowing: " + p.currentQuality()
                + "\nPicture: " + p.width + " × " + p.height + "\nBuffered: " + Math.max(0, p.buffered() - p.position()) / 1000 + " s\nTLS: " + io.github.cidstech.gingerpipe.net.Tls.description + "\n\nAvailable here:\n");
        for (Codecs.Choice c : p.choices) b.append(c.label).append("  ").append(c.fmt.codecs).append(c.smooth ? "" : "  (software)").append('\n');
        text(a, "Stats", b.toString());
    }
    static void chapters(MainActivity a, Watch w) {
        Choices c = new Choices();
        for (final Watch.Chapter k : w.chapters) c.add(Ui.clock(k.startMs) + "   " + k.title, () -> Player.get().seek(k.startMs));
        show(a, "Chapters", c, false);
    }

    static View comment(final MainActivity a, final Watch.Comment c) {
        LinearLayout r = new LinearLayout(a);
        r.setBackgroundDrawable(Ui.card());
        r.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        ImageView av = new ImageView(a);
        r.addView(av, Ui.lin(Ui.dp(32), Ui.dp(32)));
        Images.avatar(av, c.avatar, Ui.dp(32));
        LinearLayout w = Ui.column(a);
        w.setPadding(Ui.dp(10), 0, 0, 0);
        w.addView(Ui.lines(Ui.bold(Ui.text(a, c.author == null || c.author.trim().length() == 0 ? c.when : c.author + "  " + c.when, 12, c.creator ? Ui.RED : Ui.dim)), 1));
        w.addView(Ui.text(a, c.text, 14, Ui.text));
        boolean replies = c.repliesToken != null;
        boolean liked = c.likes != null && c.likes.trim().length() > 0;
        if (liked || replies) {
            LinearLayout foot = Ui.row(a);
            foot.setPadding(0, Ui.dp(6), 0, 0);
            if (liked) {
                ImageView thumb = new ImageView(a);
                thumb.setImageDrawable(new Icons(Icons.LIKE, Ui.dim, Ui.dp(14)));
                foot.addView(thumb);
                TextView n = Ui.text(a, c.likes.trim(), 12, Ui.dim);
                n.setPadding(Ui.dp(4), 0, Ui.dp(16), 0);
                foot.addView(n);
            }
            if (replies) foot.addView(Ui.text(a, "View " + c.replies + ("1".equals(c.replies) ? " reply" : " replies"), 12, Ui.dim));
            w.addView(foot);
        }
        r.addView(w, Ui.lin(0, Ui.WRAP, 1));
        if (replies) { r.setFocusable(true); r.setOnClickListener(v -> replies(a, c)); }
        return r;
    }

    private static void replies(final MainActivity a, Watch.Comment c) {
        final LinearLayout l = Ui.column(a);
        l.setBackgroundColor(Ui.bg);
        final TextView wait = Ui.text(a, "Loading…", 14, Ui.dim);
        wait.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        l.addView(wait);
        ScrollView s = new ScrollView(a);
        s.addView(l);
        new AlertDialog.Builder(a).setTitle("Replies").setView(s).setPositiveButton("Close", null).show();
        loadReplies(a, l, wait, c.repliesToken);
    }
    private static void loadReplies(final MainActivity a, final LinearLayout l, final TextView foot, final String token) {
        foot.setText("Loading…");
        foot.setOnClickListener(null);
        App.bg(() -> YouTube.comments(token), (r, e) -> {
            if (e != null) { foot.setText(Player.friendly(e)); return; }
            l.removeView(foot);
            for (Watch.Comment x : r.list) l.addView(comment(a, x));
            if (r.next != null) { foot.setText("Show more"); l.addView(foot); foot.setOnClickListener(v -> loadReplies(a, l, foot, r.next)); }
        });
    }
}
