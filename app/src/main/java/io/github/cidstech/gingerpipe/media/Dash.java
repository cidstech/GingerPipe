package io.github.cidstech.gingerpipe.media;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.cidstech.gingerpipe.yt.Stream;

/** Describes a video's separate picture and sound files as a DASH manifest, which gives us adaptive quality. */
public final class Dash {
    private Dash() {}

    public static String manifest(Stream s, List<Stream.Fmt> video, List<Stream.Fmt> audio) {
        StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" "
                + "profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\" type=\"static\" minBufferTime=\"PT2S\" mediaPresentationDuration=\"PT"
                + String.format(Locale.US, "%.3f", Math.max(1000, s.durationMs) / 1000.0) + "S\"><Period>");
        Map<String, List<Stream.Fmt>> sets = new LinkedHashMap<>();
        for (Stream.Fmt f : video) put(sets, "v" + f.mime + f.codecs.split("\\.")[0], f);
        for (Stream.Fmt f : audio) put(sets, "a" + f.mime + f.trackId, f);
        int id = 0;
        for (Map.Entry<String, List<Stream.Fmt>> e : sets.entrySet()) {
            boolean isVideo = e.getKey().charAt(0) == 'v';
            Stream.Fmt first = e.getValue().get(0);
            b.append("<AdaptationSet id=\"").append(++id).append("\" contentType=\"").append(isVideo ? "video" : "audio")
                    .append("\" mimeType=\"").append(first.mime).append("\" subsegmentAlignment=\"true\"");
            if (first.trackId != null) b.append(" lang=\"").append(esc(first.trackId.split("\\.")[0])).append('"');
            b.append('>');
            if (first.trackDefault) b.append("<Role schemeIdUri=\"urn:mpeg:dash:role:2011\" value=\"main\"/>");
            for (Stream.Fmt f : e.getValue()) {
                b.append("<Representation id=\"").append(esc(f.key())).append("\" codecs=\"").append(esc(f.codecs))
                        .append("\" bandwidth=\"").append(f.bitrate).append('"');
                if (isVideo) b.append(" width=\"").append(f.width).append("\" height=\"").append(f.height).append("\" frameRate=\"").append(f.fps).append('"');
                else b.append(" audioSamplingRate=\"").append(f.sampleRate).append('"');
                b.append("><BaseURL>").append(esc(f.url)).append("</BaseURL><SegmentBase indexRange=\"").append(f.indexStart).append('-').append(f.indexEnd)
                        .append("\"><Initialization range=\"0-").append(f.initEnd).append("\"/></SegmentBase></Representation>");
            }
            b.append("</AdaptationSet>");
        }
        return b.append("</Period></MPD>").toString();
    }

    private static void put(Map<String, List<Stream.Fmt>> m, String k, Stream.Fmt f) {
        List<Stream.Fmt> l = m.get(k);
        if (l == null) m.put(k, l = new ArrayList<>());
        l.add(f);
    }

    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
}
