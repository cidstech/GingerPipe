package io.github.cidstech.gingerpipe.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.net.HttpURLConnection;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.media.Player;
import io.github.cidstech.gingerpipe.net.Http;
import io.github.cidstech.gingerpipe.yt.Watch;

/** The picture, the captions and the controls on top of them. */
final class PlayerView extends FrameLayout implements SurfaceHolder.Callback {
    private final WatchView watch;
    private final MainActivity main;
    private final Player player = Player.get();
    private final SurfaceView surface;
    private final ImageView poster, preview;
    private final TextView captions, message, title, now, total, hint;
    private final FrameLayout controls;
    private final LinearLayout top, bottom, centre;
    private final ImageView playButton, fullButton, prev, next, cc, gear;
    private final ProgressBar spinner;
    private final SeekLine line;
    private final GestureDetector gestures;
    private boolean visible = true, locked, mini;
    private final View lockButton;
    private int mode;               // 0 undecided, 1 brightness, 2 volume, 3 dismiss
    private float startValue, downX, downY;
    private String shown = "";

    private final Runnable hide = () -> { if (player.playing()) show(false); };
    private final Runnable hideHint = new Runnable() { @Override public void run() { hint().setVisibility(GONE); } };
    private final Runnable clock = new Runnable() { @Override public void run() { update(); postDelayed(this, 250); } };
    private TextView hint() { return hint; }

    PlayerView(MainActivity a, WatchView w) {
        super(a);
        main = a; watch = w;
        setBackgroundColor(0xff000000);
        surface = new SurfaceView(a);
        surface.getHolder().addCallback(this);
        if (android.os.Build.VERSION.SDK_INT < 11) surface.getHolder().setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
        addView(surface, Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        poster = new ImageView(a);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setBackgroundColor(0xff000000);
        addView(poster, Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.CENTER));

        captions = Ui.text(a, "", 16, 0xffffffff);
        captions.setGravity(Gravity.CENTER);
        captions.setPadding(Ui.dp(6), Ui.dp(2), Ui.dp(6), Ui.dp(2));
        CardView.LayoutParamsFix.margins(this, captions, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, Ui.dp(12), 0, Ui.dp(12), Ui.dp(18));

        controls = new FrameLayout(a);
        controls.setBackgroundColor(0x66000000);
        addView(controls, Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.CENTER));

        top = Ui.row(a);
        top.setBackgroundColor(0x66000000);
        top.addView(Ui.button(a, Icons.DOWN, 0xffffffff, "Minimize", v -> watch.minimize()), Ui.lin(Ui.dp(44), Ui.dp(44)));
        title = Ui.lines(Ui.text(a, "", 15, 0xffffffff), 1);
        top.addView(title, Ui.lin(0, Ui.WRAP, 1));
        cc = Ui.button(a, Icons.CC, 0xffffffff, "Captions", v -> Menus.captions(main));
        lockButton = Ui.button(a, Icons.LOCK, 0xffffffff, "Lock controls", v -> { locked = true; show(false); hint("Controls locked. Hold the screen to unlock."); });
        gear = Ui.button(a, Icons.GEAR, 0xffffffff, "Player settings", v -> Menus.player(main));
        for (View b : new View[]{cc, lockButton, gear}) top.addView(b, Ui.lin(Ui.dp(44), Ui.dp(44)));
        controls.addView(top, Ui.frame(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        centre = Ui.row(a);
        prev = Ui.button(a, Icons.PREV, 0xffffffff, "Previous", v -> watch.previous());
        playButton = Ui.button(a, Icons.PLAY, 0xffffffff, "Play", v -> { player.toggle(); keep(); });
        playButton.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        playButton.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
        next = Ui.button(a, Icons.NEXT, 0xffffffff, "Next", v -> watch.next());
        centre.addView(prev, Ui.lin(Ui.dp(56), Ui.dp(56)));
        LinearLayout.LayoutParams lp = Ui.lin(Ui.dp(72), Ui.dp(72));
        lp.setMargins(Ui.dp(16), 0, Ui.dp(16), 0);
        centre.addView(playButton, lp);
        centre.addView(next, Ui.lin(Ui.dp(56), Ui.dp(56)));
        controls.addView(centre, Ui.frame(Ui.WRAP, Ui.WRAP, Gravity.CENTER));

        bottom = Ui.row(a);
        bottom.setBackgroundColor(0x66000000);
        now = Ui.text(a, "0:00", 12, 0xffffffff);
        now.setPadding(Ui.dp(10), 0, Ui.dp(2), 0);
        total = Ui.text(a, "0:00", 12, 0xffffffff);
        line = new SeekLine(a);
        line.listener = (ms, done) -> { scrub(ms, done); keep(); };
        fullButton = Ui.button(a, Icons.FULL, 0xffffffff, "Full screen", v -> watch.toggleFullscreen());
        bottom.addView(now);
        bottom.addView(line, Ui.lin(0, Ui.dp(40), 1));
        bottom.addView(total);
        bottom.addView(fullButton, Ui.lin(Ui.dp(44), Ui.dp(40)));
        controls.addView(bottom, Ui.frame(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));

        preview = new ImageView(a);
        preview.setBackgroundColor(0xff000000);
        preview.setVisibility(GONE);
        FrameLayout.LayoutParams pp = Ui.frame(Ui.dp(160), Ui.dp(90), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        pp.bottomMargin = Ui.dp(48);
        addView(preview, pp);

        spinner = new ProgressBar(a);
        addView(spinner, Ui.frame(Ui.dp(56), Ui.dp(56), Gravity.CENTER));
        message = Ui.text(a, "", 15, 0xffffffff);
        message.setGravity(Gravity.CENTER);
        message.setBackgroundColor(0xaa000000);
        message.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
        message.setOnClickListener(v -> { if (player.error != null) player.retry(); });
        CardView.LayoutParamsFix.margins(this, message, Gravity.CENTER, Ui.dp(24), 0, Ui.dp(24), 0);
        hint = Ui.bold(Ui.text(a, "", 14, 0xffffffff));
        hint.setBackgroundColor(0xcc000000);
        hint.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        hint.setVisibility(GONE);
        CardView.LayoutParamsFix.margins(this, hint, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, Ui.dp(52), 0, 0);

        gestures = new GestureDetector(a, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (mini) watch.expand(); else if (locked) hint("Controls locked. Hold the screen to unlock."); else show(!visible);
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (mini || locked || !player.ready() || player.stream.live) return true;
                int s = Prefs.num("double_tap", 10);
                float x = e.getX() / getWidth();
                if (x < 0.4f) { player.seek(player.position() - s * 1000L); hint("« " + s + " seconds"); }
                else if (x > 0.6f) { player.seek(player.position() + s * 1000L); hint(s + " seconds »"); }
                else player.toggle();
                return true;
            }
            @Override public void onLongPress(MotionEvent e) { if (locked) { locked = false; hint("Unlocked"); show(true); } }
        });
        refresh();
    }

    // ---- surface ------------------------------------------------------------------------------

    @Override public void surfaceCreated(SurfaceHolder h) { player.surface(h); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { player.surface(null); }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int w = r - l, h = b - t, vw = player.width, vh = player.height;
        if (vw > 0 && vh > 0 && w > 0 && h > 0) {
            boolean fill = watch.fullscreen() && Prefs.on("zoom_fill", false);
            boolean wide = vw * (long) h > (long) w * vh;
            int sw = wide != fill ? w : (int) ((long) h * vw / vh), sh = wide != fill ? (int) ((long) w * vh / vw) : h;
            surface.layout((w - sw) / 2, (h - sh) / 2, (w - sw) / 2 + sw, (h - sh) / 2 + sh);
        }
    }

    void attach() { removeCallbacks(clock); post(clock); }
    void detach() { removeCallbacks(clock); }

    // ---- controls -----------------------------------------------------------------------------

    private final android.graphics.Rect bars = new android.graphics.Rect();
    void setMini(boolean m) { mini = m; if (m) show(false); refresh(); }
    boolean locked() { return locked; }

    /** In full screen the system bars float over us. Keep the buttons clear of them; the picture stays put. */
    @Override protected boolean fitSystemWindows(android.graphics.Rect r) {
        bars.set(r);
        insetControls();
        return false;
    }
    private void insetControls() {
        if (watch.fullscreen()) controls.setPadding(bars.left, bars.top, bars.right, bars.bottom);
        else controls.setPadding(0, 0, 0, 0);
    }

    void show(boolean on) {
        visible = on && !mini && !locked;
        insetControls();
        controls.setVisibility(visible ? VISIBLE : GONE);
        if (visible) { update(); keep(); if (!isInTouchMode()) playButton.requestFocus(); }
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) captions.getLayoutParams();
        p.bottomMargin = Ui.dp(visible ? 48 : 18);
        captions.setLayoutParams(p);
        watch.controlsShown(visible);
    }
    boolean controlsVisible() { return visible; }
    private void keep() { removeCallbacks(hide); postDelayed(hide, 3500); }

    void hint(String s) {
        hint.setText(s);
        hint.setVisibility(VISIBLE);
        removeCallbacks(hideHint);
        postDelayed(hideHint, 1600);
    }

    void refresh() {
        boolean full = watch.fullscreen(), playing = player.playing();
        title.setText(player.item == null ? "" : player.item.title);
        title.setVisibility(full ? VISIBLE : INVISIBLE);
        lockButton.setVisibility(full ? VISIBLE : GONE);
        cc.setVisibility(player.stream != null && !player.stream.captions.isEmpty() ? VISIBLE : GONE);
        cc.setImageDrawable(new Icons(Icons.CC, player.captionTrack != null ? 0xffff5252 : 0xffffffff, Ui.dp(24)));
        String icon = player.ended ? Icons.REPLAY : playing ? Icons.PAUSE : Icons.PLAY;
        playButton.setImageDrawable(new Icons(icon, 0xffffffff, Ui.dp(44)));
        playButton.setContentDescription(playing ? "Pause" : "Play");
        fullButton.setImageDrawable(new Icons(full ? Icons.UNFULL : Icons.FULL, 0xffffffff, Ui.dp(24)));
        prev.setVisibility(watch.hasPrevious() ? VISIBLE : INVISIBLE);
        next.setVisibility(watch.hasNext() ? VISIBLE : INVISIBLE);
        boolean busy = player.loading || player.buffering && player.error == null || player.status != null;
        spinner.setVisibility(busy && player.active() ? VISIBLE : GONE);
        centre.setVisibility(busy || player.error != null ? INVISIBLE : VISIBLE);
        String m = player.error != null ? player.error + (mini ? "" : "\n\nTap to try again") : player.status;
        message.setText(m);
        message.setVisibility(m == null ? GONE : VISIBLE);
        FrameLayout.LayoutParams mp = (FrameLayout.LayoutParams) message.getLayoutParams();
        mp.topMargin = player.status != null ? Ui.dp(96) : 0;
        message.setLayoutParams(mp);
        line.segments = player.segments;
        if (player.watch != null) line.chapters = player.watch.chapters; else line.chapters = new java.util.ArrayList<Watch.Chapter>();
        poster.setVisibility(player.width > 0 && player.error == null ? GONE : VISIBLE);
        if (player.item != null && player.width == 0) Images.thumb(poster, player.item, Ui.dp(480));
        captions.setTextSize(Prefs.num("caption_size", 16) * (mini ? 0.5f : full && Ui.tablet(main) ? 1.4f : 1));
        captions.setBackgroundColor("outline".equals(Prefs.str("caption_style", "box")) ? 0 : 0xbb000000);
        captions.setShadowLayer(Ui.dp(2), 0, 0, 0xff000000);
        setKeepScreenOn(playing);
        update();
    }

    private void update() {
        long pos = player.position(), dur = player.duration();
        if (!line.dragging()) {
            now.setText(Ui.clock(pos));
            total.setText(player.stream != null && player.stream.live ? "LIVE" : Ui.clock(dur));
        }
        line.set(pos, player.buffered(), player.stream != null && player.stream.live ? 0 : dur);
        String c = player.captions == null ? "" : player.captions.at(pos);
        if (!c.equals(shown)) { shown = c; captions.setText(c); }
        captions.setVisibility(c.length() == 0 ? GONE : VISIBLE);
    }

    private void scrub(long ms, boolean done) {
        now.setText(Ui.clock(ms));
        String label = Ui.clock(ms);
        for (Watch.Chapter k : line.chapters) if (k.startMs <= ms) label = Ui.clock(ms) + " · " + k.title;
        hint(label);
        if (done) { preview.setVisibility(GONE); player.seek(ms); } else storyboard(ms);
    }

    // ---- storyboard previews ------------------------------------------------------------------

    private String sheetUrl;
    private Bitmap sheet;
    private boolean sheetBusy;

    /** Shows the small preview frame YouTube provides for each few seconds of video. */
    private void storyboard(long ms) {
        if (player.stream == null || player.stream.storyboard == null || mini || !Prefs.on("seek_preview", true)) return;
        try {
            String[] parts = player.stream.storyboard.split("\\|");
            int level = Math.min(parts.length - 2, 2);
            String[] f = parts[level + 1].split("#");
            int w = Integer.parseInt(f[0]), h = Integer.parseInt(f[1]), count = Integer.parseInt(f[2]), cols = Integer.parseInt(f[3]), rows = Integer.parseInt(f[4]);
            long every = Long.parseLong(f[5]);
            if (every <= 0) every = Math.max(1, player.duration() / Math.max(1, count));
            int n = (int) Math.min(count - 1, ms / every), per = cols * rows;
            final String url = parts[0].replace("$L", String.valueOf(level)).replace("$N", f[6]).replace("$M", String.valueOf(n / per)) + "&sigh=" + f[7];
            if (url.equals(sheetUrl) && sheet != null) {
                int x = n % per % cols * w, y = n % per / cols * h;
                if (x + w <= sheet.getWidth() && y + h <= sheet.getHeight()) {
                    preview.setImageBitmap(Bitmap.createBitmap(sheet, x, y, w, h));
                    preview.setVisibility(VISIBLE);
                }
            } else if (!sheetBusy) {
                sheetBusy = true;
                App.bg(() -> {
                    HttpURLConnection c = Http.open(url, null);
                    try { return BitmapFactory.decodeStream(c.getInputStream()); } finally { c.disconnect(); }
                }, (b, e) -> { sheetBusy = false; if (b != null) { sheet = b; sheetUrl = url; } });
            }
        } catch (RuntimeException ignored) { /* an unfamiliar format just means no preview */ }
    }

    // ---- gestures -----------------------------------------------------------------------------

    @Override public boolean onTouchEvent(MotionEvent e) {
        gestures.onTouchEvent(e);
        int a = e.getAction();
        if (a == MotionEvent.ACTION_DOWN) { mode = 0; downX = e.getRawX(); downY = e.getRawY(); return true; }
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        if (locked) return true;
        if (a == MotionEvent.ACTION_MOVE && mode == 0) {
            int slop = Ui.dp(24);
            if (mini && Math.abs(dx) > slop) mode = 3;
            else if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                if (!watch.fullscreen() || mini) mode = 3;
                else if (Prefs.on("gestures", true)) {
                    boolean left = e.getX() < getWidth() / 2f;
                    mode = left ? 1 : 2;
                    downY = e.getRawY();
                    if (left) {
                        float b = main.getWindow().getAttributes().screenBrightness;
                        startValue = b < 0 ? 0.5f : b;
                    } else {
                        AudioManager am = (AudioManager) main.getSystemService(Context.AUDIO_SERVICE);
                        startValue = am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    }
                }
            }
        }
        if (a == MotionEvent.ACTION_MOVE && (mode == 1 || mode == 2)) {
            float v = Math.max(0, Math.min(1, startValue - (e.getRawY() - downY) / getHeight() * 1.3f));
            if (mode == 1) {
                WindowManager.LayoutParams p = main.getWindow().getAttributes();
                p.screenBrightness = Math.max(0.02f, v);
                main.getWindow().setAttributes(p);
                hint("Brightness " + Math.round(v * 100) + "%");
            } else {
                AudioManager am = (AudioManager) main.getSystemService(Context.AUDIO_SERVICE);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0);
                hint("Volume " + Math.round(v * 100) + "%");
            }
        }
        if (a == MotionEvent.ACTION_UP && mode == 3) {
            if (mini) { if (Math.abs(dx) > Ui.dp(50) || dy > Ui.dp(50)) watch.close(); else if (dy < -Ui.dp(30)) watch.expand(); }
            else if (dy > Ui.dp(60)) watch.minimize();
            else if (dy < -Ui.dp(60)) watch.toggleFullscreen();
        }
        return true;
    }

    /** Remote controls and keyboards while the video has the whole screen. */
    boolean key(int k) {
        if (locked) return k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN;
        if (visible) { keep(); return false; }
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT: player.seek(player.position() - 10000); hint("« 10 seconds"); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: player.seek(player.position() + 10000); hint("10 seconds »"); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: show(true); return true;
            default: return false;
        }
    }
}
