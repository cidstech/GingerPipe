package io.github.cidstech.gingerpipe.media;

import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;

/** Joins real downloads: -Dsamples=DIR holding v.mp4, a.m4a, v.webm and a.webm. */
public class JoinerTest {
    private static File dir() {
        String d = System.getenv("GINGER_SAMPLES");
        Assume.assumeTrue("no samples", d != null && new File(d, "v.mp4").exists());
        return new File(d);
    }
    @Test public void mp4() throws Exception {
        File d = dir(), out = new File(d, "joined.mp4");
        Mp4Joiner.join(out, new Mux.Job(), new File(d, "v.mp4"), new File(d, "a.m4a"));
        assertTrue(out.length() > 100000);
    }
    @Test public void soundOnly() throws Exception {
        File d = dir(), out = new File(d, "joined.m4a");
        Mp4Joiner.join(out, new Mux.Job(), new File(d, "a.m4a"));
        assertTrue(out.length() > 10000);
    }
    @Test public void webm() throws Exception {
        File d = dir(), out = new File(d, "joined.webm");
        WebmJoiner.join(out, new Mux.Job(), new File(d, "v.webm"), new File(d, "a.webm"));
        assertTrue(out.length() > 100000);
    }
}
