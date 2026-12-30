package io.github.cidstech.gingerpipe.media;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/** Joins a VP9 file and an Opus file into one WebM, without re-encoding. */
final class WebmJoiner {
    private static final long SEGMENT = 0x18538067L, INFO = 0x1549A966L, TRACKS = 0x1654AE6BL, CLUSTER = 0x1F43B675L;
    private WebmJoiner() {}

    private static final class El { long id, at, body, size; long end() { return body + size; } }
    private static final class Cluster { El el; long time, out; boolean audio; }

    private static El element(RandomAccessFile f, long at) throws IOException {
        El e = new El();
        e.at = at;
        f.seek(at);
        int b = f.readUnsignedByte(), n = 1;
        for (int m = 0x80; n <= 4 && (b & m) == 0; m >>= 1) n++;
        if (n > 4) throw new IOException("Bad WebM element");
        e.id = b;
        for (int i = 1; i < n; i++) e.id = e.id << 8 | f.readUnsignedByte();
        b = f.readUnsignedByte(); n = 1;
        for (int m = 0x80; n <= 8 && (b & m) == 0; m >>= 1) n++;
        if (n > 8) throw new IOException("Bad WebM size");
        long v = b & ((1 << (8 - n)) - 1);
        boolean unknown = v == (1 << (8 - n)) - 1;
        for (int i = 1; i < n; i++) { int x = f.readUnsignedByte(); unknown &= x == 0xff; v = v << 8 | x; }
        e.body = f.getFilePointer();
        e.size = unknown ? f.length() - e.body : v;
        if (e.end() > f.length()) throw new IOException("Truncated WebM");
        return e;
    }

    private static byte[] bytes(RandomAccessFile f, long at, long n) throws IOException {
        if (n > 32 << 20) throw new IOException("Oversized WebM element");
        byte[] b = new byte[(int) n];
        f.seek(at);
        f.readFully(b);
        return b;
    }

    static void join(File out, Mux.Job job, File video, File audio) throws IOException {
        RandomAccessFile v = new RandomAccessFile(video, "r");
        try {
            RandomAccessFile a = new RandomAccessFile(audio, "r");
            try { join(out, job, v, a); } finally { a.close(); }
        } finally { v.close(); }
    }

    private static El[] scan(RandomAccessFile f, List<Cluster> clusters, boolean audio) throws IOException {
        El head = element(f, 0), seg = element(f, head.end()), info = null, tracks = null;
        if (seg.id != SEGMENT) throw new IOException("Not a WebM file");
        for (long p = seg.body; p < seg.end(); ) {
            El e = element(f, p);
            if (e.id == INFO) info = e;
            if (e.id == TRACKS) tracks = e;
            if (e.id == CLUSTER) {
                Cluster c = new Cluster();
                c.el = e; c.audio = audio;
                El t = element(f, e.body);
                if (t.id != 0xE7) throw new IOException("Unexpected WebM cluster");
                for (byte x : bytes(f, t.body, t.size)) c.time = c.time << 8 | (x & 0xff);
                clusters.add(c);
            }
            p = e.end();
        }
        if (info == null || tracks == null || clusters.isEmpty()) throw new IOException("Incomplete WebM");
        return new El[]{head, info, tracks};
    }

    private static void join(File out, Mux.Job job, RandomAccessFile v, RandomAccessFile a) throws IOException {
        List<Cluster> vc = new ArrayList<>(), ac = new ArrayList<>(), all = new ArrayList<>();
        El[] vh = scan(v, vc, false), ah = scan(a, ac, true);
        for (int i = 0, j = 0; i < vc.size() || j < ac.size(); )
            all.add(j == ac.size() || i < vc.size() && vc.get(i).time <= ac.get(j).time ? vc.get(i++) : ac.get(j++));

        byte[] head = bytes(v, 0, vh[0].end()), info = bytes(v, vh[1].at, vh[1].end() - vh[1].at);
        ByteArrayOutputStream tb = new ByteArrayOutputStream();
        tb.write(bytes(v, vh[2].body, vh[2].size));
        tb.write(retrack(bytes(a, vh(ah), ah[2].size)));
        byte[] tracks = wrap(TRACKS, tb.toByteArray());

        // Cue entries have a fixed size, so the clusters' positions are known before writing.
        long cues = cues(vc).length, pos = info.length + tracks.length + cues;
        for (Cluster c : all) { c.out = pos; pos += c.el.end() - c.el.at; }

        OutputStream o = new BufferedOutputStream(new FileOutputStream(out), 1 << 16);
        try {
            o.write(head);
            id(o, SEGMENT); size8(o, pos);
            o.write(info); o.write(tracks); o.write(cues(vc));
            byte[] buf = new byte[1 << 16];
            for (Cluster c : all) {
                if (job.cancelled) throw new IOException("Cancelled");
                long len = c.el.end() - c.el.at;
                if (c.audio) {
                    byte[] b = bytes(a, c.el.at, len);
                    renumber(a, c.el, b);
                    o.write(b);
                } else {
                    v.seek(c.el.at);
                    for (long left = len; left > 0; ) {
                        int n = v.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n <= 0) throw new IOException("Truncated WebM");
                        o.write(buf, 0, n);
                        left -= n;
                    }
                }
            }
        } finally { o.close(); }
    }

    private static long vh(El[] h) { return h[2].body; }

    /** Points every block of an audio cluster at track 2. */
    private static void renumber(RandomAccessFile f, El cluster, byte[] b) throws IOException {
        for (long p = cluster.body; p < cluster.end(); ) {
            El e = element(f, p);
            if (e.id == 0xA3) b[(int) (e.body - cluster.at)] = (byte) 0x82;
            if (e.id == 0xA0) for (long q = e.body; q < e.end(); ) {
                El x = element(f, q);
                if (x.id == 0xA1) b[(int) (x.body - cluster.at)] = (byte) 0x82;
                q = x.end();
            }
            p = e.end();
        }
    }

    /** Rewrites TrackNumber and TrackUID of the single audio TrackEntry. */
    private static byte[] retrack(byte[] entry) throws IOException {
        int p = 1, n = 1;                                      // skip id 0xAE and its size
        if ((entry[0] & 0xff) != 0xAE) throw new IOException("Unexpected WebM track");
        for (int m = 0x80; (entry[p] & m) == 0; m >>= 1) n++;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0xD7); b.write(0x81); b.write(2);              // TrackNumber = 2
        b.write(0x73); b.write(0xC5); b.write(0x81); b.write(2); // TrackUID = 2
        for (int i = p + n; i < entry.length; ) {
            int s = i, idLen = 1;
            for (int m = 0x80; (entry[i] & m) == 0; m >>= 1) idLen++;
            int id = 0;
            for (int k = 0; k < idLen; k++) id = id << 8 | (entry[i + k] & 0xff);
            i += idLen;
            int sl = 1;
            for (int m = 0x80; (entry[i] & m) == 0; m >>= 1) sl++;
            long size = entry[i] & ((1 << (8 - sl)) - 1);
            for (int k = 1; k < sl; k++) size = size << 8 | (entry[i + k] & 0xff);
            i += sl + (int) size;
            if (id != 0xD7 && id != 0x73C5) b.write(entry, s, i - s);
        }
        return wrap(0xAE, b.toByteArray());
    }

    private static byte[] cues(List<Cluster> clusters) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (Cluster c : clusters) {
            ByteArrayOutputStream p = new ByteArrayOutputStream(), t = new ByteArrayOutputStream();
            p.write(0xB3); p.write(0x88); u64(p, c.time);      // CueTime
            t.write(0xF7); t.write(0x81); t.write(1);          // CueTrack
            t.write(0xF1); t.write(0x88); u64(t, c.out);       // CueClusterPosition
            p.write(wrap(0xB7, t.toByteArray()));
            b.write(wrap(0xBB, p.toByteArray()));
        }
        return wrap(0x1C53BB6BL, b.toByteArray());
    }

    private static byte[] wrap(long id, byte[] body) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        id(b, id); size8(b, body.length); b.write(body);
        return b.toByteArray();
    }
    private static void id(OutputStream o, long id) throws IOException {
        for (int s = 24; s >= 0; s -= 8) if (id >> s != 0) o.write((int) (id >> s) & 0xff);
    }
    private static void size8(OutputStream o, long n) throws IOException { u64(o, n | 1L << 56); }
    private static void u64(OutputStream o, long v) throws IOException { for (int s = 56; s >= 0; s -= 8) o.write((int) (v >>> s) & 0xff); }
}
