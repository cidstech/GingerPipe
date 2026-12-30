package io.github.cidstech.gingerpipe.media;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.view.SurfaceHolder;

import java.io.File;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.yt.Stream;

/**
 * Playback through Android's own MediaPlayer, for Android 2.3 - 4.0 where nothing else exists.
 * It can only play single files, so it gets YouTube's combined 360p file through a local proxy
 * (these versions can't make modern HTTPS connections themselves). When a video has no such file,
 * the picture and sound are fetched separately and joined on the device first.
 */
final class SystemEngine implements Engine, MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener,
        MediaPlayer.OnErrorListener, MediaPlayer.OnInfoListener, MediaPlayer.OnBufferingUpdateListener, MediaPlayer.OnVideoSizeChangedListener {
    private final Context ctx;
    private final Events events;
    private MediaPlayer mp;
    private Stream stream;
    private SurfaceHolder holder;
    private boolean prepared, want, ended, released;
    private long startAt;
    private int percent, generation;
    private Mux.Job job;
    private float volume = 1;

    SystemEngine(Context c, Events e) { ctx = c; events = e; }

    @Override public void open(Stream s, long startMs, boolean play) {
        stream = s; want = play; startAt = startMs; ended = false;
        final int gen = ++generation;
        if (job != null) job.cancelled = true;
        events.onState(true, false);
        if (s.file != null) { start(s.file); return; }
        if (s.live) {
            events.onError("Live streams need Android 4.1 or newer.", false);
            return;
        }
        if (s.progressive != null) {
            try { start(Proxy.get().url(s.progressive.url, yt18Agent())); }
            catch (Exception e) { events.onError("Couldn't start the streaming proxy: " + e.getMessage(), false); }
            return;
        }
        final Mux.Job j = job = new Mux.Job();
        final File out = new File(cache(), "watch.mp4");
        events.onStatus("Preparing video…");
        App.bg(() -> {
            Stream.Fmt v = Mux.legacyVideo(s), a = Mux.bestAudio(s, true, null, true);
            if (v == null || a == null) throw new java.io.IOException("No format this Android version can play.");
            Mux.fetch(v, a, s.ua, cache(), out, j, (done, total) -> App.ui(() -> {
                if (gen == generation && !released) events.onStatus("Preparing video… " + (total > 0 ? done * 100 / total : 0) + "%");
            }));
            return out.getAbsolutePath();
        }, (path, err) -> {
            if (gen != generation || released || j.cancelled) return;
            events.onStatus(null);
            if (err != null) events.onError("Couldn't prepare the video: " + err.getMessage(), true); else start(path);
        });
    }

    private String yt18Agent() { return io.github.cidstech.gingerpipe.yt.Client.ANDROID.ua; }

    private File cache() {
        File d = ctx.getExternalCacheDir();
        return d != null ? d : ctx.getCacheDir();
    }

    private void start(String url) {
        kill();
        try {
            mp = new MediaPlayer();
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setOnPreparedListener(this);
            mp.setOnCompletionListener(this);
            mp.setOnErrorListener(this);
            mp.setOnInfoListener(this);
            mp.setOnBufferingUpdateListener(this);
            mp.setOnVideoSizeChangedListener(this);
            if (holder != null) mp.setDisplay(holder);
            if (url.startsWith("/")) {
                // The system's media process can't open our private files by name, only through us.
                java.io.FileInputStream in = new java.io.FileInputStream(url);
                try { mp.setDataSource(in.getFD()); } finally { in.close(); }
            } else mp.setDataSource(url);
            mp.prepareAsync();
        } catch (Exception e) {
            events.onError("Couldn't open this video: " + e.getMessage(), false);
        }
    }

    private void kill() {
        prepared = false;
        if (mp != null) { try { mp.release(); } catch (Exception ignored) { } mp = null; }
    }

    @Override public void onPrepared(MediaPlayer m) {
        if (m != mp) return;
        prepared = true;
        mp.setVolume(volume, volume);
        if (startAt > 0) mp.seekTo((int) startAt);
        if (want) mp.start();
        events.onState(false, false);
        events.onTracks();
    }
    @Override public void onCompletion(MediaPlayer m) { ended = true; events.onState(false, true); }
    @Override public boolean onError(MediaPlayer m, int what, int extra) {
        if (m != mp) return true;
        boolean io = what == MediaPlayer.MEDIA_ERROR_SERVER_DIED || extra == -1004 || extra == -110;
        kill();
        // What Android 2.x says when its decoder only takes H.264's baseline profile. YouTube now uses main.
        boolean codec = what == 1 && extra == Integer.MIN_VALUE;
        events.onError(codec ? "This device's video decoder can't play YouTube's current format." : "Android's player gave up on this video (" + what + ", " + extra + ")", io);
        return true;
    }
    @Override public boolean onInfo(MediaPlayer m, int what, int extra) {
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) events.onState(true, false);
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) events.onState(false, false);
        return false;
    }
    @Override public void onBufferingUpdate(MediaPlayer m, int p) { percent = p; }
    @Override public void onVideoSizeChanged(MediaPlayer m, int w, int h) { if (w > 0 && h > 0) events.onSize(w, h); }

    @Override public void surface(SurfaceHolder h) {
        holder = h;
        if (mp != null) try { mp.setDisplay(h); } catch (Exception ignored) { }
    }
    @Override public void play(boolean on) {
        want = on;
        if (!prepared) return;
        if (on) { ended = false; mp.start(); } else mp.pause();
        events.onState(false, false);
    }
    @Override public boolean playing() { return want && !ended; }
    @Override public void seek(long ms) {
        ended = false;
        if (prepared) mp.seekTo((int) Math.max(0, ms)); else startAt = ms;
    }
    @Override public long position() { return prepared ? mp.getCurrentPosition() : startAt; }
    @Override public long duration() { return prepared && mp.getDuration() > 0 ? mp.getDuration() : stream == null ? 0 : stream.durationMs; }
    @Override public long buffered() { return duration() * percent / 100; }
    @Override public void speed(float s) {
        if (Build.VERSION.SDK_INT >= 23 && prepared && want) mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(s));
    }
    @Override public void volume(float v) { volume = v; if (prepared) mp.setVolume(v, v); }
    @Override public void quality(Codecs.Choice c) { }
    @Override public void audioTrack(String id) { }
    @Override public String current() { return prepared ? "360p" : null; }
    @Override public boolean canChoose() { return false; }
    @Override public void release() {
        released = true;
        generation++;
        if (job != null) job.cancelled = true;
        kill();
    }
}
