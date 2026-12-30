package io.github.cidstech.gingerpipe.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.widget.ImageView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.net.Http;
import io.github.cidstech.gingerpipe.yt.Item;

/** Loads pictures into views with a memory and a disk cache. */
final class Images {
    private static final int BUDGET = (int) Math.min(24 << 20, Runtime.getRuntime().maxMemory() / 6);
    private static final long DISK = 40L << 20;
    private static int used;
    private static final LinkedHashMap<String, Bitmap> MEMORY = new LinkedHashMap<>(64, 0.75f, true);
    // Newest first, so what is on screen now loads before what was scrolled past.
    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(3, 3, 30, TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>() {
        @Override public boolean offer(Runnable r) { return offerFirst(r); }
    });
    private Images() {}

    static void thumb(ImageView v, Item i, int widthPx) {
        if (i.type == Item.VIDEO && i.id != null) {
            // Built from the id: always JPEG, which every Android version decodes.
            String q = Prefs.on("data_saver", false) || widthPx <= 360 ? "mqdefault" : "hq720";
            load(v, "https://i.ytimg.com/vi/" + i.id + "/" + q + ".jpg", "https://i.ytimg.com/vi/" + i.id + "/mqdefault.jpg", widthPx, false);
        } else load(v, i.thumb, null, widthPx, false);
    }

    static void avatar(ImageView v, String url, int px) {
        // "-rj" asks Google's image server for JPEG instead of WebP.
        if (url != null && (url.contains("ggpht.com") || url.contains("googleusercontent.com")) && url.contains("=") && !url.endsWith("-rj")) url += "-rj";
        load(v, url, null, px, true);
    }

    static void load(final ImageView v, final String url, final String fallback, final int px, final boolean round) {
        final String key = url + (round ? "@o" : "@") + px;
        if (key.equals(v.getTag()) && v.getDrawable() != null) return;
        v.setTag(key);
        v.setImageDrawable(null);
        if (url == null || url.length() == 0) return;
        Bitmap hit;
        synchronized (MEMORY) { hit = MEMORY.get(key); }
        if (hit != null) { v.setImageBitmap(hit); return; }
        POOL.execute(() -> {
            if (!key.equals(v.getTag())) return;
            Bitmap b = fetch(url, px);
            if (b == null && fallback != null) b = fetch(fallback, px);
            if (b == null) return;
            if (round) b = circle(b);
            final Bitmap r = b;
            synchronized (MEMORY) {
                if (MEMORY.put(key, r) == null) used += r.getRowBytes() * r.getHeight();
                java.util.Iterator<Map.Entry<String, Bitmap>> it = MEMORY.entrySet().iterator();
                while (used > BUDGET && it.hasNext()) { Bitmap old = it.next().getValue(); used -= old.getRowBytes() * old.getHeight(); it.remove(); }
            }
            App.ui(() -> { if (key.equals(v.getTag())) v.setImageBitmap(r); });
        });
    }

    private static Bitmap fetch(String url, int px) {
        File dir = new File(App.ctx().getCacheDir(), "img"), f = new File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length());
        try {
            if (!f.exists()) {
                dir.mkdirs();
                HttpURLConnection c = Http.open(url, null);
                byte[] d;
                try {
                    if (c.getResponseCode() != 200) return null;
                    InputStream in = c.getInputStream();
                    d = Http.readAll(in);
                } finally { c.disconnect(); }
                File t = File.createTempFile("img", null, dir);
                FileOutputStream o = new FileOutputStream(t);
                try { o.write(d); } finally { o.close(); }
                t.renameTo(f);
                if (Math.random() < 0.02) trim(dir);
            } else f.setLastModified(System.currentTimeMillis());
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int s = 1;
            // Memory is tight before Android 3.0, so never decode more than the screen can show.
            int want = Build.VERSION.SDK_INT < 11 ? Math.min(px, App.ctx().getResources().getDisplayMetrics().widthPixels) : px;
            while (o.outWidth / (s * 2) >= want) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            if (Build.VERSION.SDK_INT < 16) o.inPreferredConfig = Bitmap.Config.RGB_565;
            // Android 2.3 counts pixels against a heap of 16 MB or so. Purgeable ones live in shared memory instead.
            if (Build.VERSION.SDK_INT < 11) o.inPurgeable = o.inInputShareable = true;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) f.delete();
            return b;
        } catch (Exception | OutOfMemoryError e) { return null; }
    }

    private static void trim(File dir) {
        File[] l = dir.listFiles();
        if (l == null) return;
        Arrays.sort(l, (a, b) -> Long.valueOf(b.lastModified()).compareTo(a.lastModified()));
        long sum = 0;
        for (File f : l) { sum += f.length(); if (sum > DISK) f.delete(); }
    }

    static void clear() {
        synchronized (MEMORY) { MEMORY.clear(); used = 0; }
        File[] l = new File(App.ctx().getCacheDir(), "img").listFiles();
        if (l != null) for (File f : l) f.delete();
    }

    private static Bitmap circle(Bitmap s) {
        int n = Math.min(s.getWidth(), s.getHeight());
        Bitmap o = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(s, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(o).drawCircle(n / 2f, n / 2f, n / 2f, p);
        return o;
    }
}
