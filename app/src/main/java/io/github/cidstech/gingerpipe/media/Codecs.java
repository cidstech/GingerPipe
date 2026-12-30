package io.github.cidstech.gingerpipe.media;

import android.os.Build;

import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo;
import com.google.android.exoplayer2.mediacodec.MediaCodecUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.yt.Stream;

/** Works out which of a video's formats this device can really play, and which codec suits it. */
public final class Codecs {
    private Codecs() {}

    /** One entry in the quality menu. */
    public static final class Choice {
        public int quality;
        public String label;
        public Stream.Fmt fmt;      // null for automatic
        public boolean smooth;      // a decoder claims it can keep up
    }

    private static final Map<String, List<MediaCodecInfo>> CACHE = new HashMap<>();

    static String exoMime(Stream.Fmt f) {
        if (f.codecs.startsWith("avc1")) return "video/avc";
        if (f.codecs.startsWith("vp9") || f.codecs.startsWith("vp09")) return "video/x-vnd.on2.vp9";
        if (f.codecs.startsWith("av01")) return "video/av01";
        if (f.codecs.startsWith("mp4a")) return "audio/mp4a-latm";
        if (f.codecs.startsWith("opus")) return "audio/opus";
        return f.mime;
    }

    private static synchronized List<MediaCodecInfo> decoders(String mime) {
        List<MediaCodecInfo> l = CACHE.get(mime);
        if (l == null) {
            try { l = MediaCodecUtil.getDecoderInfos(mime, false, false); } catch (Exception e) { l = Collections.emptyList(); }
            CACHE.put(mime, l);
        }
        return l;
    }

    /** 0 = cannot play, 1 = software or beyond the advertised speed, 2 = hardware says yes. */
    static int support(Stream.Fmt f) {
        String mime = exoMime(f);
        int best = 0;
        for (MediaCodecInfo d : decoders(mime)) {
            // Size alone isn't enough: many old software decoders only take H.264's baseline profile.
            try { if (!d.isFormatFunctionallySupported(new Format.Builder().setSampleMimeType(mime).setCodecs(f.codecs).build())) continue; }
            catch (Exception e) { continue; }
            boolean soft = d.name.startsWith("OMX.google.") || d.name.startsWith("c2.android.");
            boolean fits;
            if (Build.VERSION.SDK_INT >= 21) {
                fits = d.isVideoSizeAndRateSupportedV21(f.width, f.height, f.fps);
                if (!fits && !d.isVideoSizeAndRateSupportedV21(f.width, f.height, -1)) continue;
            } else if ("video/avc".equals(mime)) {
                try { fits = f.width * f.height <= MediaCodecUtil.maxH264DecodableFrameSize(); } catch (Exception e) { fits = false; }
                if (!fits) continue;
                // Pre-Lollipop decoders don't state a frame rate; few manage 60 fps above 720p.
                fits = f.fps <= 30 || f.width * f.height <= 1280 * 720;
            } else {
                fits = f.width * f.height <= 1920 * 1088;
            }
            best = Math.max(best, soft ? 1 : fits ? 2 : 1);
        }
        return best;
    }

    /** Quality menu for this device, best first. */
    public static List<Choice> choices(Stream s) {
        String want = Prefs.str("codec", "auto");
        boolean sixty = Prefs.on("allow_60fps", true), unsupported = Prefs.on("show_unsupported", false);
        Map<String, Choice> byLabel = new HashMap<>();
        Map<String, Integer> scores = new HashMap<>();
        for (Stream.Fmt f : s.video) {
            if (f.hdr || f.quality() > 1440 || (!sixty && f.fps > 32 && hasPlain(s, f))) continue;
            int support = support(f);
            if (support == 0 && !unsupported) continue;
            String mime = exoMime(f);
            // VP9 and AV1 are smaller for the same picture, but only worth it in hardware.
            int score = support * 100 + (mime.endsWith("avc") ? (support == 2 ? 20 : 30) : mime.endsWith("vp9") ? (support == 2 ? 30 : 20) : 10);
            if (want.equals("h264") && mime.endsWith("avc") || want.equals("vp9") && mime.endsWith("vp9") || want.equals("av1") && mime.endsWith("av01")) score += 1000;
            String key = f.quality() + (f.fps > 32 ? "p60" : "p");
            Integer old = scores.get(key);
            if (old != null && (old > score || old == score && byLabel.get(key).fmt.bitrate >= f.bitrate)) continue;
            Choice c = new Choice();
            c.quality = f.quality();
            c.label = key;
            c.fmt = f;
            c.smooth = support == 2;
            byLabel.put(key, c);
            scores.put(key, score);
        }
        List<Choice> out = new ArrayList<>(byLabel.values());
        Collections.sort(out, (a, b) -> a.quality != b.quality ? b.quality - a.quality : b.fmt.fps - a.fmt.fps);
        return out;
    }

    private static boolean hasPlain(Stream s, Stream.Fmt f) {
        for (Stream.Fmt o : s.video) if (o.quality() == f.quality() && o.fps <= 32) return true;
        return false;
    }

    /** Best match for a wanted quality: that one, else the next lower, else the lowest. */
    public static Choice pick(List<Choice> l, int quality) {
        for (Choice c : l) if (c.quality <= quality) return c;
        return l.isEmpty() ? null : l.get(l.size() - 1);
    }
}
