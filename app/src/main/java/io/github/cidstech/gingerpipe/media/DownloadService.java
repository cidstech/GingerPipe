package io.github.cidstech.gingerpipe.media;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.File;
import java.io.IOException;
import java.util.List;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.data.Db;
import io.github.cidstech.gingerpipe.yt.Item;
import io.github.cidstech.gingerpipe.yt.Stream;
import io.github.cidstech.gingerpipe.yt.YouTube;

/** Works through the download queue, one video at a time. */
public final class DownloadService extends Service {
    public static Runnable onChange;            // set by the Downloads screen while it is visible
    private static volatile Db.Download current;
    private static volatile Mux.Job job;
    private static boolean working;

    /** Queues a download. fmt null = sound only. */
    public static void add(Context c, Item i, Stream.Fmt fmt, String label, String audioTrack) {
        Db.Download d = new Db.Download();
        d.video = i.id; d.title = i.title; d.channel = i.channel; d.thumb = i.thumb; d.label = label;
        d.vkey = fmt == null ? null : fmt.key();
        d.akey = audioTrack;
        Db.get().enqueue(d);
        kick(c);
    }
    public static void kick(Context c) {
        Intent i = new Intent(c, DownloadService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }
    public static void remove(Db.Download d, boolean deleteFile) {
        if (current != null && current.id == d.id && job != null) job.cancelled = true;
        Db.get().delete(d);
        if (deleteFile && d.path != null) new File(d.path).delete();
        changed();
    }
    private static void changed() { App.ui(() -> { if (onChange != null) onChange.run(); }); }

    public static File folder() {
        String custom = Prefs.str("download_folder", "");
        return custom.length() > 0 ? new File(custom) : new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "GingerPipe");
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        startForeground(2, Notices.build(this, "Downloads", "Downloading", "Starting…", Notices.open(this, "downloads"), true, 0));
        if (!working) { working = true; new Thread(this::work, "downloads").start(); }
        return START_NOT_STICKY;
    }

    private void work() {
        PowerManager.WakeLock wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GingerPipe:download");
        WifiManager.WifiLock wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock("GingerPipe");
        wake.acquire(6 * 3600000L);
        wifi.acquire();
        try {
            for (Db.Download d; (d = next()) != null; ) one(d);
        } finally {
            wifi.release();
            if (wake.isHeld()) wake.release();
            App.ui(() -> {
                working = false;
                if (next() != null) { kick(this); return; }  // something was queued as we were finishing
                stopForeground(true);
                stopSelf();
            });
        }
    }

    private static Db.Download next() {
        List<Db.Download> l = Db.get().downloads();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).state == Db.Download.QUEUED || l.get(i).state == Db.Download.RUNNING) return l.get(i);
        return null;
    }

    private void one(final Db.Download d) {
        final Mux.Job j = new Mux.Job();
        current = d; job = j;
        d.state = Db.Download.RUNNING; d.error = null;
        Db.get().update(d);
        changed();
        final NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        try {
            if (Prefs.on("download_wifi_only", false) && !Prefs.onWifi()) throw new IOException("Waiting for Wi-Fi (see Settings)");
            if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) throw new IOException("Storage isn't available");
            Stream s = YouTube.stream(d.video, false);
            if (s.live) throw new IOException("Live streams can't be downloaded");
            Stream.Fmt v = null;
            if (d.vkey != null) {
                for (Stream.Fmt f : s.video) if (f.key().equals(d.vkey)) v = f;
                if (v == null) throw new IOException("That quality is no longer available");
            }
            Stream.Fmt a = Mux.bestAudio(s, v == null || v.mp4(), d.akey, false);
            if (a == null) throw new IOException("No matching sound track");
            File dir = folder();
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't create " + dir + ". Allow storage access and try again.");
            String name = safe(d.title) + " [" + d.video + "]" + (v == null ? "" : " " + d.label) + (d.akey == null ? "" : " " + d.akey.split("\\.")[0]);
            File out = new File(dir, name + (v == null ? ".m4a" : v.mp4() ? ".mp4" : ".webm"));
            Mux.fetch(v, a, s.ua, new File(dir, ".parts"), out, j, (done, total) -> {
                int pc = (int) (done * 100 / Math.max(1, total));
                if (pc == d.percent) return;
                d.percent = pc;
                Db.get().update(d);
                nm.notify(2, Notices.build(this, "Downloads", d.title, pc + "%", Notices.open(this, "downloads"), true, pc));
                changed();
            });
            d.path = out.getAbsolutePath();
            d.state = Db.Download.DONE;
            d.percent = 100;
            MediaScannerConnection.scanFile(this, new String[]{d.path}, null, null);
            nm.notify((int) (100 + d.id), Notices.build(this, "Downloads", d.title, "Download complete", Notices.open(this, "downloads"), false, -1));
        } catch (Exception e) {
            if (j.cancelled) return;
            android.util.Log.w(App.TAG, "download failed", e);
            d.state = Db.Download.FAILED;
            d.error = Player.friendly(e);
            nm.notify((int) (100 + d.id), Notices.build(this, "Downloads", d.title, "Download failed: " + d.error, Notices.open(this, "downloads"), false, -1));
        } finally {
            current = null; job = null;
            if (!j.cancelled) Db.get().update(d);
            changed();
        }
    }

    static String safe(String title) {
        String t = String.valueOf(title).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        // FAT cards cap names at 255 characters and dislike trailing dots.
        if (t.length() > 80) t = t.substring(0, 80).trim();
        return t.replaceAll("[. ]+$", "");
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
