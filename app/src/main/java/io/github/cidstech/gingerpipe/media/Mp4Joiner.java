package io.github.cidstech.gingerpipe.media;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Joins YouTube's fragmented single-track MP4 files into one ordinary MP4 with its index up front,
 * without re-encoding. Written from the ISO 14496-12 layout because MediaMuxer only appeared in
 * Android 4.3 and players on the oldest versions can't read fragmented files at all.
 */
final class Mp4Joiner {
    private Mp4Joiner() {}

    private static final class Ints {
        int[] a = new int[4096]; int n;
        void add(int v) { if (n == a.length) { int[] b = new int[n * 2]; System.arraycopy(a, 0, b, 0, n); a = b; } a[n++] = v; }
    }

    private static final class Chunk { long offset, bytes, time, out; int samples; Track track; }

    private static final class Track implements java.io.Closeable {
        RandomAccessFile file;
        int id, timescale, defDur, defSize, defFlags;
        long duration;
        boolean video;
        byte[] tkhd, mdhd, hdlr, header, dinf, stsd;    // whole boxes copied from the source
        final Ints dur = new Ints(), size = new Ints(), cto = new Ints(), sync = new Ints();
        boolean anyCto;
        final List<Chunk> chunks = new ArrayList<>();
        @Override public void close() throws IOException { file.close(); }
    }

    static void join(File out, Mux.Job job, File... sources) throws IOException {
        List<Track> tracks = new ArrayList<>();
        try {
            for (File f : sources) {
                Track t = new Track();
                t.file = new RandomAccessFile(f, "r");
                tracks.add(t);
                read(t);
                if (t.size.n == 0) throw new IOException("Empty media file");
                t.id = tracks.size();
            }
            write(out, job, tracks);
        } finally {
            for (Track t : tracks) t.close();
        }
    }

    // ---- reading ------------------------------------------------------------------------------

    private static void read(Track t) throws IOException {
        long pos = 0, len = t.file.length();
        byte[] h = new byte[16];
        while (pos + 8 <= len) {
            t.file.seek(pos);
            t.file.readFully(h, 0, 8);
            ByteBuffer b = ByteBuffer.wrap(h);
            long size = b.getInt() & 0xffffffffL;
            int type = b.getInt();
            int head = 8;
            if (size == 1) { t.file.readFully(h, 8, 8); size = ByteBuffer.wrap(h).getLong(8); head = 16; }
            if (size == 0) size = len - pos;
            if (size < head || pos + size > len) throw new IOException("Truncated MP4");
            if (type == 0x6d6f6f76 /* moov */ || type == 0x6d6f6f66 /* moof */) {
                if (size > 32 << 20) throw new IOException("Oversized MP4 index");
                byte[] d = new byte[(int) size - head];
                t.file.readFully(d);
                if (type == 0x6d6f6f76) moov(t, ByteBuffer.wrap(d)); else moof(t, ByteBuffer.wrap(d), pos);
            }
            pos += size;
        }
    }

    private interface Visit { void box(int type, ByteBuffer body, byte[] whole) throws IOException; }

    private static void each(ByteBuffer b, Visit v) throws IOException {
        while (b.remaining() >= 8) {
            int at = b.position(), size = b.getInt(at), type = b.getInt(at + 4);
            if (size < 8 || size > b.remaining()) throw new IOException("Bad MP4 box");
            byte[] whole = new byte[size];
            b.get(whole);
            v.box(type, (ByteBuffer) ByteBuffer.wrap(whole, 8, size - 8), whole);
        }
    }

    private static void moov(Track t, ByteBuffer b) throws IOException {
        each(b, (type, body, whole) -> {
            switch (type) {
                case 0x7472616b: case 0x6d646961: case 0x6d696e66: case 0x7374626c: case 0x6d766578: // trak mdia minf stbl mvex
                    moov(t, body); break;
                case 0x746b6864: t.tkhd = whole; break;
                case 0x6d646864: t.mdhd = whole; t.timescale = body.getInt(body.position() + (whole[8] == 1 ? 20 : 12)); break;
                case 0x68646c72: t.hdlr = whole; t.video = body.getInt(body.position() + 8) == 0x76696465; break;
                case 0x766d6864: case 0x736d6864: t.header = whole; break;  // vmhd smhd
                case 0x64696e66: t.dinf = whole; break;
                case 0x73747364: t.stsd = whole; break;
                case 0x74726578: { // trex
                    int p = body.position();
                    t.defDur = body.getInt(p + 12); t.defSize = body.getInt(p + 16); t.defFlags = body.getInt(p + 20);
                    break;
                }
                default:
            }
        });
    }

    private static void moof(Track t, ByteBuffer b, long moofAt) throws IOException {
        each(b, (type, traf, whole) -> {
            if (type != 0x74726166) return;
            final long[] base = {moofAt};
            final int[] def = {t.defDur, t.defSize, t.defFlags};
            final long[] next = {-1};
            each(traf, (k, x, w) -> {
                int flags = x.getInt() & 0xffffff;
                if (k == 0x74666864) { // tfhd
                    x.getInt();
                    if ((flags & 1) != 0) base[0] = x.getLong();
                    if ((flags & 2) != 0) x.getInt();
                    if ((flags & 8) != 0) def[0] = x.getInt();
                    if ((flags & 16) != 0) def[1] = x.getInt();
                    if ((flags & 32) != 0) def[2] = x.getInt();
                } else if (k == 0x7472756e) { // trun
                    int n = x.getInt();
                    Chunk c = new Chunk();
                    c.track = t;
                    c.samples = n;
                    c.offset = (flags & 1) != 0 ? base[0] + x.getInt() : next[0];
                    if (c.offset < 0) throw new IOException("MP4 fragment without data offset");
                    c.time = t.duration;
                    int first = (flags & 4) != 0 ? x.getInt() : 0;
                    for (int i = 0; i < n; i++) {
                        int d = (flags & 0x100) != 0 ? x.getInt() : def[0];
                        int s = (flags & 0x200) != 0 ? x.getInt() : def[1];
                        int f = (flags & 0x400) != 0 ? x.getInt() : i == 0 && (flags & 4) != 0 ? first : def[2];
                        int o = (flags & 0x800) != 0 ? x.getInt() : 0;
                        t.dur.add(d); t.size.add(s); t.cto.add(o);
                        t.anyCto |= o != 0;
                        if ((f & 0x10000) == 0) t.sync.add(t.size.n);
                        t.duration += d;
                        c.bytes += s;
                    }
                    next[0] = c.offset + c.bytes;
                    if (n > 0) t.chunks.add(c);
                }
            });
        });
    }

    // ---- writing ------------------------------------------------------------------------------

    private static void write(File out, Mux.Job job, List<Track> tracks) throws IOException {
        List<Chunk> order = new ArrayList<>();
        int[] at = new int[tracks.size()];
        while (true) {                                    // interleave by time
            Chunk best = null; int which = -1;
            for (int i = 0; i < at.length; i++) {
                Track t = tracks.get(i);
                if (at[i] == t.chunks.size()) continue;
                Chunk c = t.chunks.get(at[i]);
                if (best == null || c.time * (double) best.track.timescale < best.time * (double) t.timescale) { best = c; which = i; }
            }
            if (best == null) break;
            order.add(best);
            at[which]++;
        }
        long media = 0;
        for (Chunk c : order) media += c.bytes;

        byte[] ftyp = box("ftyp", d -> { d.writeBytes("isom"); d.writeInt(0x200); d.writeBytes("isomiso2avc1mp41"); });
        boolean wide = media > 0xf0000000L;
        long moovSize = moovBox(tracks, wide).length;     // same size whatever the offsets are
        long pos = ftyp.length + moovSize + 16;
        for (Chunk c : order) { c.out = pos; pos += c.bytes; }

        DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(out), 1 << 16));
        try {
            o.write(ftyp);
            o.write(moovBox(tracks, wide));
            o.writeInt(1); o.writeBytes("mdat"); o.writeLong(media + 16);
            byte[] buf = new byte[1 << 16];
            for (Chunk c : order) {
                if (job.cancelled) throw new IOException("Cancelled");
                RandomAccessFile f = c.track.file;
                f.seek(c.offset);
                for (long left = c.bytes; left > 0; ) {
                    int n = f.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n <= 0) throw new IOException("Truncated media data");
                    o.write(buf, 0, n);
                    left -= n;
                }
            }
        } finally { o.close(); }
    }

    private interface Body { void write(DataOutputStream d) throws IOException; }

    private static byte[] box(String type, Body body) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); d.writeBytes(type);
        body.write(d);
        byte[] r = b.toByteArray();
        ByteBuffer.wrap(r).putInt(0, r.length);
        return r;
    }

    private static byte[] moovBox(List<Track> tracks, boolean wide) throws IOException {
        long longest = 0;
        for (Track t : tracks) longest = Math.max(longest, t.duration * 1000 / t.timescale);
        final long ms = longest;
        return box("moov", m -> {
            m.write(box("mvhd", d -> {
                d.writeInt(0); d.writeInt(0); d.writeInt(0); d.writeInt(1000); d.writeInt((int) ms);
                d.writeInt(0x10000); d.writeShort(0x100); d.writeShort(0); d.writeLong(0);
                matrix(d);
                for (int i = 0; i < 6; i++) d.writeInt(0);
                d.writeInt(tracks.size() + 1);
            }));
            for (Track t : tracks) m.write(trak(t, wide));
        });
    }

    private static void matrix(DataOutputStream d) throws IOException {
        for (int v : new int[]{0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000}) d.writeInt(v);
    }

    private static byte[] trak(Track t, boolean wide) throws IOException {
        long ms = t.duration * 1000 / t.timescale;
        int delay = t.cto.a[0];
        return box("trak", k -> {
            k.write(box("tkhd", d -> {
                d.writeInt(7); d.writeInt(0); d.writeInt(0); d.writeInt(t.id); d.writeInt(0); d.writeInt((int) ms); d.writeLong(0);
                d.writeShort(0); d.writeShort(0); d.writeShort(t.video ? 0 : 0x100); d.writeShort(0);
                matrix(d);
                d.write(t.tkhd, t.tkhd.length - 8, 8); // width and height
            }));
            if (delay > 0) k.write(box("edts", e -> e.write(box("elst", d -> {
                d.writeInt(0); d.writeInt(1); d.writeInt((int) ms); d.writeInt(delay); d.writeInt(0x10000);
            }))));
            k.write(box("mdia", m -> {
                m.write(box("mdhd", d -> {
                    d.writeInt(0x1000000); d.writeLong(0); d.writeLong(0); d.writeInt(t.timescale); d.writeLong(t.duration);
                    d.write(t.mdhd, t.mdhd.length - 4, 4); // language
                }));
                m.write(t.hdlr);
                m.write(box("minf", n -> {
                    n.write(t.header); n.write(t.dinf);
                    n.write(box("stbl", s -> { s.write(t.stsd); tables(t, s, wide); }));
                }));
            }));
        });
    }

    private static void runs(DataOutputStream s, String type, Ints v) throws IOException {
        int runs = 0;
        for (int i = 0; i < v.n; i++) if (i == 0 || v.a[i] != v.a[i - 1]) runs++;
        final int count = runs;
        s.write(box(type, d -> {
            d.writeInt(0); d.writeInt(count);
            for (int i = 0; i < v.n; ) {
                int j = i;
                while (j < v.n && v.a[j] == v.a[i]) j++;
                d.writeInt(j - i); d.writeInt(v.a[i]);
                i = j;
            }
        }));
    }

    private static void tables(Track t, DataOutputStream s, boolean wide) throws IOException {
        runs(s, "stts", t.dur);
        if (t.anyCto) runs(s, "ctts", t.cto);
        if (t.video) s.write(box("stss", d -> { d.writeInt(0); d.writeInt(t.sync.n); for (int i = 0; i < t.sync.n; i++) d.writeInt(t.sync.a[i]); }));
        s.write(box("stsc", d -> {
            List<int[]> e = new ArrayList<>();
            for (int i = 0; i < t.chunks.size(); i++) {
                int n = t.chunks.get(i).samples;
                if (e.isEmpty() || e.get(e.size() - 1)[1] != n) e.add(new int[]{i + 1, n});
            }
            d.writeInt(0); d.writeInt(e.size());
            for (int[] x : e) { d.writeInt(x[0]); d.writeInt(x[1]); d.writeInt(1); }
        }));
        s.write(box("stsz", d -> { d.writeInt(0); d.writeInt(0); d.writeInt(t.size.n); for (int i = 0; i < t.size.n; i++) d.writeInt(t.size.a[i]); }));
        s.write(box(wide ? "co64" : "stco", d -> {
            d.writeInt(0); d.writeInt(t.chunks.size());
            for (Chunk c : t.chunks) if (wide) d.writeLong(c.out); else d.writeInt((int) c.out);
        }));
    }
}
