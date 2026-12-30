package io.github.cidstech.gingerpipe.media;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.util.HashMap;
import java.util.Map;

import io.github.cidstech.gingerpipe.net.Http;
import io.github.cidstech.gingerpipe.yt.Stream;

/** Fetches a video's separate parts (resuming if interrupted) and joins them into one file. */
public final class Mux {
    private static final int CHUNK = 8 << 20;
    private Mux() {}

    public static final class Job { public volatile boolean cancelled; }
    public interface Progress { void at(long done, long total); }

    /** Best sound that can live in the same file as the picture. */
    public static Stream.Fmt bestAudio(Stream s, boolean mp4, String trackId, boolean small) {
        Stream.Fmt best = null;
        for (int pass = 0; pass < 2 && best == null; pass++) for (Stream.Fmt f : s.audio) {
            if (f.mp4() != mp4 || f.drc && pass == 0) continue;
            if (f.trackId != null && !(trackId != null ? trackId.equals(f.trackId) : f.trackDefault)) continue;
            if (best == null || (small ? f.bitrate < best.bitrate : f.bitrate > best.bitrate)) best = f;
        }
        return best;
    }

    static Stream.Fmt legacyVideo(Stream s) {
        Stream.Fmt best = null;
        for (Stream.Fmt f : s.video)
            if (f.codecs.startsWith("avc1") && f.quality() <= 360 && (best == null || f.quality() > best.quality())) best = f;
        return best;
    }

    public static void fetch(Stream.Fmt video, Stream.Fmt audio, String ua, File tmp, File out, Job job, Progress p) throws IOException {
        if (!tmp.isDirectory() && !tmp.mkdirs()) throw new IOException("Can't write to storage");
        String base = out.getName();
        File v = video == null ? null : new File(tmp, base + "." + video.key().hashCode() + ".v.part");
        File a = audio == null ? null : new File(tmp, base + "." + audio.key().hashCode() + ".a.part");
        long total = (video == null ? 0 : video.size) + (audio == null ? 0 : audio.size);
        long vs = video == null ? 0 : video.size;
        // The parts and the joined file exist side by side for a moment.
        long have = (v == null ? 0 : v.length()) + (a == null ? 0 : a.length());
        android.os.StatFs fs = new android.os.StatFs(tmp.getPath());
        if ((long) fs.getAvailableBlocks() * fs.getBlockSize() < total * 2 - have + (4 << 20)) throw new IOException("Not enough free space");
        if (video != null) get(video, ua, v, job, n -> p.at(n, total));
        if (audio != null) get(audio, ua, a, job, n -> p.at(vs + n, total));
        File joined = new File(tmp, base + ".joining");
        try {
            if (video == null) Mp4Joiner.join(joined, job, a);
            else if (video.mp4()) { if (a == null) Mp4Joiner.join(joined, job, v); else Mp4Joiner.join(joined, job, v, a); }
            else WebmJoiner.join(joined, job, v, a);
            out.delete();
            if (!joined.renameTo(out)) throw new IOException("Couldn't save the finished file");
        } finally { joined.delete(); }
        if (v != null) v.delete();
        if (a != null) a.delete();
    }

    private interface Count { void at(long n); }

    private static void get(Stream.Fmt f, String ua, File to, Job job, Count count) throws IOException {
        RandomAccessFile out = new RandomAccessFile(to, "rw");
        try {
            long at = out.length();
            if (at > f.size) { out.setLength(0); at = 0; }
            out.seek(at);
            byte[] buf = new byte[32768];
            int failures = 0;
            long shown = 0;
            while (at < f.size) {
                if (job.cancelled) throw new IOException("Cancelled");
                Map<String, String> h = new HashMap<>();
                h.put("User-Agent", ua);
                h.put("Range", "bytes=" + at + "-" + Math.min(f.size, at + CHUNK) + "");
                HttpURLConnection c = null;
                try {
                    c = Http.open(f.url, h);
                    int code = c.getResponseCode();
                    if (code != 206) throw new IOException("YouTube answered " + code);
                    InputStream in = c.getInputStream();
                    int n;
                    while (at < f.size && (n = in.read(buf, 0, (int) Math.min(buf.length, f.size - at))) > 0) {
                        if (job.cancelled) throw new IOException("Cancelled");
                        out.write(buf, 0, n);
                        at += n;
                        failures = 0;
                        long now = System.currentTimeMillis();
                        if (now - shown > 400) { shown = now; count.at(at); }
                    }
                } catch (IOException e) {
                    if (job.cancelled || ++failures > 4) throw e;
                    try { Thread.sleep(1000L * failures); } catch (InterruptedException x) { throw e; }
                } finally { if (c != null) c.disconnect(); }
            }
            count.at(at);
        } finally { out.close(); }
    }
}
