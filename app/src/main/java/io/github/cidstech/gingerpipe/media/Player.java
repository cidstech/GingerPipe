package io.github.cidstech.gingerpipe.media;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.view.SurfaceHolder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.data.Db;
import io.github.cidstech.gingerpipe.yt.Auth;
import io.github.cidstech.gingerpipe.yt.Item;
import io.github.cidstech.gingerpipe.yt.Stream;
import io.github.cidstech.gingerpipe.yt.Watch;
import io.github.cidstech.gingerpipe.yt.YouTube;

/** The one playback session. Outlives the screen so sound can continue in the background. */
public final class Player implements Engine.Events, AudioManager.OnAudioFocusChangeListener {
    private static Player instance;
    public static Player get() { if (instance == null) instance = new Player(); return instance; }

    public interface Listener {
        void onPlayerChanged();
        void onVideoSize(int w, int h);
        void onPlayerMessage(String text);   // passing notice, e.g. a skipped segment
        void onFinished();
    }

    private final Context ctx = App.ctx();
    private Engine engine;
    private Listener listener;
    private SurfaceHolder surface;
    private int generation;
    private boolean retried, focusLost, noisyOn;
    private long lastSave;

    public Item item;
    public Stream stream;
    public Watch watch;
    public String error, status;
    public boolean loading, buffering, ended, loop;
    public float speed = 1;
    public List<Codecs.Choice> choices = new ArrayList<>();
    public Codecs.Choice choice;            // null = automatic
    public String audioTrack;
    public Captions captions;
    public Stream.Caption captionTrack;
    public List<SponsorBlock.Segment> segments = new ArrayList<>();
    public int width, height;
    public long sleepAt;
    public boolean sleepAtEnd;
    private final java.util.Set<SponsorBlock.Segment> skipped = new java.util.HashSet<>();

    private final Runnable ticker = new Runnable() { @Override public void run() { tick(); App.uiLater(this, 500); } };
    private final BroadcastReceiver noisy = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { play(false); } };

    private Player() {}

    public void listen(Listener l) { listener = l; }
    private void changed() { if (listener != null) listener.onPlayerChanged(); PlaybackService.refresh(ctx); }

    // ---- session ------------------------------------------------------------------------------

    public void open(final Item i, final String file) {
        close();
        final int gen = ++generation;
        item = i; loading = true; retried = false;
        speed = parseSpeed();
        changed();
        App.bg(() -> {
            if (file != null) {
                Stream s = new Stream();
                s.id = i.id; s.title = i.title; s.channel = i.channel; s.file = new File(file).getAbsolutePath(); s.ua = "";
                return s;
            }
            Stream s = YouTube.stream(i.id, Prefs.systemPlayer());
            if (!Prefs.systemPlayer()) Codecs.choices(s); // warms the decoder list off the main thread
            return s;
        }, (s, e) -> {
            if (gen != generation) return;
            loading = false;
            if (e != null) { error = friendly(e); changed(); return; }
            stream = s;
            if (item.title == null) item.title = s.title;
            if (item.channel == null) item.channel = s.channel;
            if (item.channelId == null) item.channelId = s.channelId;
            long at = !s.live && Prefs.on("resume", true) ? Db.get().resumeAt(i.id) : 0;
            start(at, true);
            loadExtras(gen);
        });
    }

    private static float parseSpeed() { try { return Float.parseFloat(Prefs.str("speed", "1")); } catch (Exception e) { return 1; } }

    private void start(long at, boolean play) {
        error = null; ended = false;
        if (engine == null) engine = Engine.create(ctx, this);
        engine.surface(surface);
        engine.open(stream, at, play);
        if (speed != 1) engine.speed(speed);
        choices = engine.canChoose() ? Codecs.choices(stream) : new ArrayList<Codecs.Choice>();
        int q = Prefs.quality();
        choice = q > 0 && !choices.isEmpty() ? Codecs.pick(choices, q) : null;
        engine.quality(choice);
        String lang = Prefs.str("audio_language", "original");
        audioTrack = null;
        for (Stream.Fmt f : stream.audioTracks()) {
            boolean match = lang.equals("original") ? f.trackId.endsWith(".4") || audioTrack == null && f.trackDefault
                    : f.trackId.split("[.-]")[0].equals(lang.equals("app") ? Prefs.language() : lang);
            if (match) audioTrack = f.trackId;
        }
        engine.audioTrack(audioTrack);
        if (play) focus();
        App.cancel(ticker);
        App.ui(ticker);
        changed();
    }

    private void loadExtras(final int gen) {
        if (stream.file != null) return;
        final String id = item.id;
        App.bg(() -> SponsorBlock.load(id), (l, e) -> { if (gen == generation && l != null) { segments = l; changed(); } });
        if (Prefs.on("captions", false)) {
            String lang = Prefs.str("caption_language", "");
            if (lang.length() == 0) lang = Prefs.language();
            Stream.Caption best = null;
            for (Stream.Caption c : stream.captions)
                if (c.lang != null && c.lang.split("-")[0].equals(lang) && (best == null || best.auto && !c.auto)) best = c;
            if (best != null) caption(best, null);
        }
    }

    public void retry() {
        if (item == null) return;
        long at = position();
        Item i = item; String f = stream == null ? null : stream.file;
        if (at > 0) Db.get().watched(i, at, Math.max(at * 2, duration()));
        open(i, f);
    }

    public void close() {
        generation++;
        save(true);
        App.cancel(ticker);
        if (engine != null) { engine.release(); engine = null; }
        unfocus();
        item = null; stream = null; watch = null; error = status = null; captions = null; captionTrack = null;
        loading = buffering = ended = false; sleepAtEnd = false;
        segments = new ArrayList<>(); skipped.clear(); choices = new ArrayList<>(); choice = null; audioTrack = null;
        width = height = 0;
        PlaybackService.stop(ctx);
    }

    // ---- controls -----------------------------------------------------------------------------

    public boolean active() { return item != null; }
    public boolean ready() { return engine != null && stream != null && error == null; }
    public boolean playing() { return engine != null && error == null && engine.playing(); }
    public long position() { return engine == null ? 0 : engine.position(); }
    public long duration() {
        long d = engine == null ? 0 : engine.duration();
        return d > 0 || stream == null ? d : stream.durationMs;
    }
    public long buffered() { return engine == null ? 0 : engine.buffered(); }
    public String currentQuality() { return engine == null ? null : engine.current(); }
    public boolean systemEngine() { return engine instanceof SystemEngine; }

    public void play(boolean on) {
        if (engine == null) return;
        if (on) { ended = false; focusLost = false; focus(); }
        engine.play(on);
        if (!on) save(true);
        changed();
    }
    public void toggle() { play(!playing()); }
    public void seek(long ms) {
        if (engine == null) return;
        ended = false;
        long d = duration();
        engine.seek(d > 0 ? Math.min(ms, d) : ms);
        // Going back into a skipped segment on purpose should play it.
        for (SponsorBlock.Segment s : segments) if (ms >= s.from && ms < s.to) skipped.add(s);
        changed();
    }
    public void setSpeed(float s) { speed = s; if (engine != null) engine.speed(s); changed(); }
    public void setQuality(Codecs.Choice c) { choice = c; if (engine != null) engine.quality(c); changed(); }
    public void setAudio(String id) { audioTrack = id; if (engine != null) engine.audioTrack(id); changed(); }
    public void surface(SurfaceHolder h) { surface = h; if (engine != null) engine.surface(h); }

    public void caption(final Stream.Caption c, final String translate) {
        captionTrack = c; captions = null;
        changed();
        if (c == null) return;
        final int gen = generation;
        App.bg(() -> Captions.load(c, translate), (l, e) -> {
            if (gen != generation || captionTrack != c) return;
            captions = l;
            if (e != null && listener != null) listener.onPlayerMessage("Couldn't load captions");
            changed();
        });
    }

    private void tick() {
        if (engine == null) return;
        long now = System.currentTimeMillis();
        if (sleepAt > 0 && now >= sleepAt) { sleepAt = 0; play(false); if (listener != null) listener.onPlayerMessage("Sleep timer finished"); }
        if (!playing()) return;
        long p = position();
        for (SponsorBlock.Segment s : segments) {
            if (p >= s.from && p < s.to - 500 && skipped.add(s)) {
                engine.seek(s.to);
                if (listener != null) listener.onPlayerMessage("Skipped " + s.kind);
                break;
            }
        }
        if (now - lastSave > 10000) save(false);
    }

    private void save(final boolean report) {
        if (item == null || stream == null || stream.live || engine == null) return;
        lastSave = System.currentTimeMillis();
        final long p = position(), d = duration();
        if (p < 1000) return;
        final Item i = item;
        Db.get().watched(i, p, d);
        if (report && stream.file == null && Auth.signedIn() && Prefs.on("sync_history", true))
            App.bg(() -> { YouTube.reportWatched(i.id, p, d); return null; }, null);
    }

    // ---- engine events ------------------------------------------------------------------------

    @Override public void onState(boolean buffering, boolean end) {
        this.buffering = buffering;
        if (end && !ended) {
            if (loop) { engine.seek(0); engine.play(true); return; }
            ended = true;
            save(true);
            if (item != null) Db.get().watched(item, duration(), duration());
            changed();
            if (sleepAtEnd) { sleepAtEnd = false; play(false); return; }
            if (listener != null) listener.onFinished();
            return;
        }
        changed();
    }
    @Override public void onSize(int w, int h) { width = w; height = h; if (listener != null) listener.onVideoSize(w, h); }
    @Override public void onStatus(String m) { status = m; changed(); }
    @Override public void onTracks() { changed(); }
    @Override public void onError(String message, boolean mayRetry) {
        if (mayRetry && !retried && stream != null && stream.file == null) {
            // Stream addresses expire after a few hours; get fresh ones and carry on.
            retried = true;
            final long at = position();
            final boolean play = playing();
            final int gen = generation;
            loading = true;
            changed();
            App.bg(() -> YouTube.stream(item.id, Prefs.systemPlayer()), (s, e) -> {
                if (gen != generation) return;
                loading = false;
                if (e != null) { error = friendly(e); changed(); return; }
                stream = s;
                start(at, play);
            });
            return;
        }
        error = message;
        changed();
    }

    public static String friendly(Exception e) {
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException) return "No internet connection.";
        if (e instanceof java.net.SocketTimeoutException) return "YouTube took too long to answer.";
        if (e instanceof javax.net.ssl.SSLException) return "Couldn't make a secure connection. Check that this device's date and time are right.";
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    // ---- sharing the speaker ------------------------------------------------------------------

    private void focus() {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        am.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        if (!noisyOn) { ctx.registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); noisyOn = true; }
    }
    private void unfocus() {
        ((AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE)).abandonAudioFocus(this);
        if (noisyOn) { ctx.unregisterReceiver(noisy); noisyOn = false; }
    }
    @Override public void onAudioFocusChange(int f) {
        if (engine == null) return;
        if (f == AudioManager.AUDIOFOCUS_GAIN) { engine.volume(1); if (focusLost) { focusLost = false; engine.play(true); changed(); } }
        else if (f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) engine.volume(0.3f);
        else if (playing()) { boolean brief = f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT; play(false); focusLost = brief; }
    }
}
