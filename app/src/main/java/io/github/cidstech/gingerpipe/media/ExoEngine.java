package io.github.cidstech.gingerpipe.media;

import android.annotation.TargetApi;
import android.content.Context;
import android.net.Uri;
import android.view.SurfaceHolder;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.Tracks;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.dash.DashMediaSource;
import com.google.android.exoplayer2.source.dash.DefaultDashChunkSource;
import com.google.android.exoplayer2.source.dash.manifest.DashManifestParser;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.trackselection.TrackSelectionOverride;
import com.google.android.exoplayer2.trackselection.TrackSelectionParameters;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DefaultDataSource;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;
import com.google.android.exoplayer2.video.VideoSize;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.yt.Stream;

@TargetApi(16)
final class ExoEngine implements Engine, Player.Listener {
    private final Context ctx;
    private final Events events;
    private final ExoPlayer player;
    private Stream stream;
    private String wantVideo, wantAudio;   // representation ids
    private String autoMime;
    private boolean weak;
    private long lastRescue;
    private int rescues;

    ExoEngine(Context c, Events e) {
        ctx = c.getApplicationContext();
        events = e;
        int seconds = Prefs.num("buffer", 50);
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(Math.min(15000, seconds * 1000), seconds * 1000, 1500, 3000)
                .setPrioritizeTimeOverSizeThresholds(false).build();
        player = new ExoPlayer.Builder(ctx, new DefaultRenderersFactory(ctx).setEnableDecoderFallback(true))
                .setTrackSelector(new DefaultTrackSelector(ctx)).setLoadControl(load).build();
        player.addListener(this);
    }

    @Override public void open(Stream s, long startMs, boolean play) {
        stream = s;
        wantVideo = wantAudio = null;
        try {
            player.setMediaSource(source(s), startMs > 0 ? startMs : C.TIME_UNSET);
            player.setPlayWhenReady(play);
            player.prepare();
        } catch (Exception e) {
            events.onError("Couldn't open this video: " + e.getMessage(), false);
        }
    }

    private MediaSource source(Stream s) throws Exception {
        if (s.file != null) {
            return new ProgressiveMediaSource.Factory(new DefaultDataSource.Factory(ctx)).createMediaSource(MediaItem.fromUri(Uri.parse(s.file)));
        }
        DataSource.Factory http = new DefaultHttpDataSource.Factory().setUserAgent(s.ua)
                .setConnectTimeoutMs(15000).setReadTimeoutMs(20000).setAllowCrossProtocolRedirects(false);
        if (s.live) return new HlsMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(s.hls));

        List<Codecs.Choice> choices = Codecs.choices(s);
        List<Stream.Fmt> video = new ArrayList<>();
        for (Codecs.Choice c : choices) video.add(c.fmt);
        // Automatic quality stays inside one codec, so give it the one with the most comfortable range.
        autoMime = null;
        int best = -1;
        for (String mime : new String[]{"video/avc", "video/x-vnd.on2.vp9", "video/av01"}) {
            int top = 0, count = 0;
            for (Codecs.Choice c : choices) if (c.smooth && Codecs.exoMime(c.fmt).equals(mime)) { top = Math.max(top, c.quality); count++; }
            if (count > 0 && top * 10 + count > best) { best = top * 10 + count; autoMime = mime; }
        }
        // Nothing decodes in hardware: stay at a size a processor can manage, in H.264 if it plays at all.
        weak = autoMime == null;
        if (weak) for (Codecs.Choice c : choices) if (autoMime == null || Codecs.exoMime(c.fmt).equals("video/avc")) autoMime = Codecs.exoMime(c.fmt);
        List<Stream.Fmt> audio = new ArrayList<>();
        boolean drc = Prefs.on("stable_volume", false), hasDrc = false, low = "low".equals(Prefs.str("audio_quality", "high"));
        for (Stream.Fmt f : s.audio) hasDrc |= f.drc;
        for (Stream.Fmt f : s.audio) {
            if (hasDrc && f.drc != drc) continue;
            if (!f.mp4() && android.os.Build.VERSION.SDK_INT < 21) continue; // no Opus decoder before 5.0
            if (low && f.bitrate > 80000) continue;
            audio.add(f);
        }
        if (audio.isEmpty()) audio.addAll(s.audio);
        applyTracks(); // before preparing, so the first segments already have a sensible size
        String xml = Dash.manifest(s, video, audio);
        return new DashMediaSource.Factory(new DefaultDashChunkSource.Factory(http), null)
                .createMediaSource(new DashManifestParser().parse(Uri.parse("https://www.youtube.com/"), new ByteArrayInputStream(xml.getBytes("UTF-8"))));
    }

    @Override public void onPlaybackStateChanged(int state) { events.onState(state == Player.STATE_BUFFERING, state == Player.STATE_ENDED); }
    @Override public void onIsPlayingChanged(boolean playing) { events.onState(player.getPlaybackState() == Player.STATE_BUFFERING, player.getPlaybackState() == Player.STATE_ENDED); }
    @Override public void onVideoSizeChanged(VideoSize v) {
        if (v.height > 0) events.onSize(Math.round(v.width * v.pixelWidthHeightRatio), v.height);
    }
    @Override public void onPlayerError(PlaybackException e) {
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        // Decoders sometimes die when their surface changes, for instance while the player shrinks.
        // Starting a fresh one at the same position fixes that, unless it keeps happening.
        long now = android.os.SystemClock.elapsedRealtime();
        if (e.errorCode >= 4000 && e.errorCode < 5000) {
            if (now - lastRescue > 15000) rescues = 0;
            lastRescue = now;
            if (rescues++ < 2) { player.prepare(); return; }
        }
        boolean io = e.errorCode >= 2000 && e.errorCode < 3000;
        Throwable root = e;
        while (root.getCause() != null) root = root.getCause();
        android.util.Log.w("GingerPipe", "playback error " + e.getErrorCodeName(), e);
        events.onError(io ? "Playback stopped: connection problem (" + root.getMessage() + ")" : "This device couldn't play that format (" + e.getErrorCodeName() + ")", io);
    }
    @Override public void onTracksChanged(Tracks t) { applyTracks(); events.onTracks(); }

    @Override public void quality(Codecs.Choice c) {
        wantVideo = c == null || c.fmt == null ? null : c.fmt.key();
        applyTracks();
    }
    @Override public void audioTrack(String id) { wantAudio = id; applyTracks(); }

    private void applyTracks() {
        if (stream == null) return;
        TrackSelectionParameters.Builder p = player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO).clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .setPreferredVideoMimeType(autoMime);
        if (weak) p.setMaxVideoSize(854, 480); else p.clearVideoSizeConstraints();
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            List<Integer> audio = new ArrayList<>();
            for (int i = 0; i < g.length; i++) {
                String id = g.getTrackFormat(i).id;
                if (id == null) continue;
                if (g.getType() == C.TRACK_TYPE_VIDEO && id.equals(wantVideo)) p.setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), i));
                if (g.getType() == C.TRACK_TYPE_AUDIO && wantAudio != null && id.endsWith("-" + wantAudio) && g.isTrackSupported(i)) audio.add(i);
            }
            if (!audio.isEmpty()) p.setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), audio));
        }
        TrackSelectionParameters np = p.build();
        if (!np.equals(player.getTrackSelectionParameters())) player.setTrackSelectionParameters(np);
    }

    @Override public String current() {
        Format f = player.getVideoFormat();
        if (f == null) return null;
        for (Stream.Fmt x : stream.video) if (x.key().equals(f.id)) return x.quality() + (x.fps > 32 ? "p60" : "p");
        return f.height > 0 ? f.height + "p" : null;
    }
    @Override public boolean canChoose() { return stream != null && !stream.live && stream.file == null; }
    @Override public void surface(SurfaceHolder h) { player.setVideoSurfaceHolder(h); }
    @Override public void play(boolean on) {
        if (on && player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
        if (on && player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
        player.setPlayWhenReady(on);
    }
    @Override public boolean playing() { return player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED; }
    @Override public void seek(long ms) { player.seekTo(Math.max(0, ms)); }
    @Override public long position() { return player.getCurrentPosition(); }
    @Override public long duration() { long d = player.getDuration(); return d == C.TIME_UNSET ? 0 : d; }
    @Override public long buffered() { return player.getBufferedPosition(); }
    @Override public void speed(float s) { player.setPlaybackParameters(new PlaybackParameters(s)); }
    @Override public void volume(float v) { player.setVolume(v); }
    @Override public void release() { player.release(); }
}
