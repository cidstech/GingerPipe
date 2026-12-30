package io.github.cidstech.gingerpipe.media;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import io.github.cidstech.gingerpipe.App;

/** Keeps the process alive while a video plays with the screen off or another app in front. */
public final class PlaybackService extends Service {
    private static boolean running;
    private PowerManager.WakeLock lock;

    /** Called when the app leaves the screen with something playing. */
    public static void begin(Context c) {
        if (running) return;
        Intent i = new Intent(c, PlaybackService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }
    static void refresh(Context c) { if (running) c.startService(new Intent(c, PlaybackService.class)); }
    public static void stop(Context c) { if (running) c.stopService(new Intent(c, PlaybackService.class)); }

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        lock = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GingerPipe:playback");
        lock.setReferenceCounted(false);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        Player p = Player.get();
        String a = i == null ? null : i.getAction();
        // Always enter the foreground first: Android 8+ insists once startForegroundService was used.
        startForeground(1, notice(p));
        if ("toggle".equals(a)) { p.toggle(); return START_NOT_STICKY; }
        if ("close".equals(a) || !p.active()) { stopForeground(true); stopSelf(); if (p.active()) App.ui(p::close); return START_NOT_STICKY; }
        if (p.playing()) lock.acquire(6 * 3600000L); else if (lock.isHeld()) lock.release();
        return START_NOT_STICKY;
    }

    private Notification notice(Player p) {
        boolean on = p.playing();
        String title = p.item == null || p.item.title == null ? "GingerPipe" : p.item.title;
        return Notices.build(this, "Playback", title, p.item == null ? "" : p.item.channel, Notices.open(this, "resume"), on, -1,
                new Object[]{on ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, on ? "Pause" : "Play", action("toggle")},
                new Object[]{android.R.drawable.ic_menu_close_clear_cancel, "Close", action("close")});
    }
    private PendingIntent action(String a) {
        return PendingIntent.getService(this, a.hashCode(), new Intent(this, PlaybackService.class).setAction(a), PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public void onDestroy() { running = false; if (lock.isHeld()) lock.release(); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
