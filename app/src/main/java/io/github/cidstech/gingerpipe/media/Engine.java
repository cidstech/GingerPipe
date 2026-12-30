package io.github.cidstech.gingerpipe.media;

import android.content.Context;
import android.view.SurfaceHolder;

import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.yt.Stream;

/** What the rest of the app needs from a video player. All calls on the main thread. */
interface Engine {
    interface Events {
        void onState(boolean buffering, boolean ended);
        void onSize(int width, int height);
        void onError(String message, boolean mayRetry);
        void onStatus(String message);
        void onTracks();
    }

    void open(Stream s, long startMs, boolean play);
    void surface(SurfaceHolder h);
    void play(boolean on);
    boolean playing();
    void seek(long ms);
    long position();
    long duration();
    long buffered();
    void speed(float s);
    void volume(float v);
    /** 0 = automatic. */
    void quality(Codecs.Choice c);
    void audioTrack(String trackId);
    /** Label of what is on screen right now, or null. */
    String current();
    boolean canChoose();
    void release();

    static Engine create(Context c, Events e) {
        // ExoPlayer needs MediaCodec, which arrived in Android 4.1.
        return Prefs.systemPlayer() ? new SystemEngine(c, e) : new ExoEngine(c, e);
    }
}
