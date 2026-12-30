package io.github.cidstech.gingerpipe.yt;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Everything needed to play one video. */
public final class Stream {
    public String id, title, channel, channelId, hls, storyboard, ua, notice;
    public long durationMs;
    public boolean live;
    public final List<Fmt> video = new ArrayList<>(), audio = new ArrayList<>();
    public final List<Caption> captions = new ArrayList<>();
    public Fmt progressive;                 // single file with picture and sound
    public String file;                     // set for downloaded videos

    public static final class Fmt {
        public int itag, width, height, fps, bitrate, sampleRate, channels;
        public String url, mime, codecs, label;
        public long size, initEnd, indexStart, indexEnd;
        public String trackId, trackName;   // audio language, null if there is only one
        public boolean trackDefault, drc, hdr;

        /** Unique within one video. */
        public String key() { return itag + (drc ? "-drc" : "") + (trackId == null ? "" : "-" + trackId); }
        /** YouTube's nominal quality ("1440p60" -> 1440), which differs from height on wide films. */
        public int quality() {
            int n = 0;
            for (int i = 0; label != null && i < label.length() && Character.isDigit(label.charAt(i)); i++) n = n * 10 + label.charAt(i) - '0';
            return n > 0 ? n : Math.min(width, height);
        }
        public boolean mp4() { return mime.endsWith("/mp4"); }
    }

    public static final class Caption {
        public String url, lang, name;
        public boolean auto, translatable;
    }

    static Fmt fmt(JSONObject f) {
        Fmt x = new Fmt();
        x.url = f.optString("url", null);
        x.itag = f.optInt("itag");
        String m = f.optString("mimeType");
        int semi = m.indexOf(';');
        x.mime = semi < 0 ? m : m.substring(0, semi);
        int q = m.indexOf('"');
        x.codecs = q < 0 ? "" : m.substring(q + 1, m.lastIndexOf('"'));
        x.width = f.optInt("width"); x.height = f.optInt("height"); x.fps = f.optInt("fps");
        x.bitrate = f.optInt("bitrate");
        x.size = J.num(f, "contentLength");
        x.initEnd = J.num(f, "initRange/end");
        x.indexStart = J.num(f, "indexRange/start");
        x.indexEnd = J.num(f, "indexRange/end");
        x.label = f.optString("qualityLabel", null);
        x.sampleRate = (int) J.num(f, "audioSampleRate");
        x.channels = f.optInt("audioChannels");
        x.trackId = J.str(f, "audioTrack/id");
        x.trackName = J.str(f, "audioTrack/displayName");
        x.trackDefault = "true".equals(J.str(f, "audioTrack/audioIsDefault"));
        x.drc = f.optBoolean("isDrc");
        x.hdr = String.valueOf(x.label).contains("HDR") || "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084".equals(J.str(f, "colorInfo/transferCharacteristics"))
                || "COLOR_TRANSFER_CHARACTERISTICS_ARIB_STD_B67".equals(J.str(f, "colorInfo/transferCharacteristics"));
        return x;
    }

    static Stream parse(String id, JSONObject r, Client c) {
        Stream s = new Stream();
        s.id = id; s.ua = c.ua;
        s.title = J.str(r, "videoDetails/title");
        s.channel = J.str(r, "videoDetails/author");
        s.channelId = J.str(r, "videoDetails/channelId");
        s.durationMs = J.num(r, "videoDetails/lengthSeconds") * 1000;
        s.live = "true".equals(J.str(r, "videoDetails/isLive"));
        s.hls = J.str(r, "streamingData/hlsManifestUrl");
        s.storyboard = J.str(r, "storyboards/playerStoryboardSpecRenderer/spec");
        JSONArray a = J.arr(r, "streamingData/adaptiveFormats");
        for (int i = 0; i < a.length(); i++) {
            Fmt f = fmt(a.optJSONObject(i));
            if (f.url == null || f.indexEnd == 0) continue;
            if (f.mime.startsWith("video/")) s.video.add(f); else if (f.mime.startsWith("audio/")) s.audio.add(f);
        }
        JSONArray p = J.arr(r, "streamingData/formats");
        for (int i = 0; i < p.length(); i++) {
            Fmt f = fmt(p.optJSONObject(i));
            if (f.url != null && f.itag == 18) s.progressive = f;
        }
        JSONArray t = J.arr(r, "captions/playerCaptionsTracklistRenderer/captionTracks");
        for (int i = 0; i < t.length(); i++) {
            Caption k = new Caption();
            k.url = J.str(t.opt(i), "baseUrl");
            k.lang = J.str(t.opt(i), "languageCode");
            k.name = J.text(t.opt(i), "name");
            k.auto = "asr".equals(J.str(t.opt(i), "kind"));
            k.translatable = "true".equals(J.str(t.opt(i), "isTranslatable"));
            if (k.url != null) s.captions.add(k);
        }
        return s;
    }

    /** Distinct audio tracks, default first; empty unless there is a choice. */
    public List<Fmt> audioTracks() {
        List<Fmt> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (Fmt f : audio) if (f.trackId != null && !seen.contains(f.trackId)) {
            seen.add(f.trackId);
            if (f.trackDefault) out.add(0, f); else out.add(f);
        }
        if (out.size() < 2) out.clear();
        return out;
    }
}
