package io.github.cidstech.gingerpipe.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Interface icons drawn from small path strings on a 24x24 grid, since vector drawables need Android 5. */
final class Icons extends Drawable {
    static final String MENU = "M3 6L21 6L21 8L3 8Z M3 11L21 11L21 13L3 13Z M3 16L21 16L21 18L3 18Z",
            SEARCH = "S2.4 O10 10 6 M14.5 14.5L20.5 20.5",
            MORE = "O12 5.5 1.9 O12 12 1.9 O12 18.5 1.9",
            BACK = "S2.4 M15 4L7 12L15 20",
            DOWN = "S2.4 M4 9L12 17L20 9",
            CLOSE = "S2.4 M5 5L19 19 M19 5L5 19",
            PLAY = "M6 3L21 12L6 21Z",
            PAUSE = "M5 4L10 4L10 20L5 20Z M14 4L19 4L19 20L14 20Z",
            REPLAY = "S2.4 M7 6.5C13 2 20.5 7 19.5 13.5C18.5 20.5 8 22 5 15 M7.5 1.5L6.5 7L12 8",
            NEXT = "M4 4L15 12L4 20Z M17 4L20 4L20 20L17 20Z",
            PREV = "M20 4L9 12L20 20Z M4 4L7 4L7 20L4 20Z",
            FULL = "S2.2 M4 9L4 4L9 4 M15 4L20 4L20 9 M20 15L20 20L15 20 M9 20L4 20L4 15",
            UNFULL = "S2.2 M9 4L9 9L4 9 M20 9L15 9L15 4 M15 20L15 15L20 15 M4 15L9 15L9 20",
            CC = "S2 M3 5L21 5L21 19L3 19Z M10.5 10.5C8 8.5 6.5 10 6.5 12C6.5 14 8 15.5 10.5 13.5 M17.5 10.5C15 8.5 13.5 10 13.5 12C13.5 14 15 15.5 17.5 13.5",
            GEAR = "S2.6 O12 12 5 M12 2L12 6 M12 18L12 22 M2 12L6 12 M18 12L22 12 M5 5L7.8 7.8 M16.2 16.2L19 19 M19 5L16.2 7.8 M7.8 16.2L5 19",
            LIKE = "M2 10L6 10L6 21L2 21Z M8 10L12 2C15 2 15 5 14 9L21 9C22.5 9 22.5 11.5 21.5 12C22.5 13 22 15 21 15.3C21.8 16.5 21 18.2 20 18.5C20.5 20 19.5 21 18 21L8 21Z",
            DISLIKE = "M22 14L18 14L18 3L22 3Z M16 14L12 22C9 22 9 19 10 15L3 15C1.5 15 1.5 12.5 2.5 12C1.5 11 2 9 3 8.7C2.2 7.5 3 5.8 4 5.5C3.5 4 4.5 3 6 3L16 3Z",
            SHARE = "S2 M7 12L17 6 M7 12L17 18 F O6 12 3 O18 5.5 3 O18 18.5 3",
            DOWNLOAD = "M9 3L15 3L15 10L20 10L12 18L4 10L9 10Z M4 19L20 19L20 21L4 21Z",
            ADD = "M10.5 4L13.5 4L13.5 10.5L20 10.5L20 13.5L13.5 13.5L13.5 20L10.5 20L10.5 13.5L4 13.5L4 10.5L10.5 10.5Z",
            HOME = "M12 3L2 12L5 12L5 21L10 21L10 15L14 15L14 21L19 21L19 12L22 12Z",
            SUBS = "S2 M3 9L21 9L21 21L3 21Z M5 6L19 6 M7 3L17 3 F M10 12L15 15L10 18Z",
            HISTORY = "S2.2 O12 12 9 M12 6.5L12 12L16 15",
            LATER = "S2 O12 12 9 F M10 8L16 12L10 16Z",
            LIST = "M3 5L15 5L15 7L3 7Z M3 10L15 10L15 12L3 12Z M3 15L10 15L10 17L3 17Z M14 13L22 17.5L14 22Z",
            MUSIC = "M9 4L20 2L20 16L18 16L18 6.5L11 8L11 18L9 18Z O8 18.5 3 O17 16.5 3",
            GAME = "M7 7L17 7C21 7 23 13 22 17C21.5 19 19 19 16.5 15.5L7.5 15.5C5 19 2.5 19 2 17C1 13 3 7 7 7Z",
            NEWS = "S2 M3 4L18 4L18 20L3 20Z M18 9L21 9L21 20L18 20 M6 8L15 8 M6 12L15 12 M6 16L12 16",
            SPORT = "S2 O12 12 9 M12 3L12 21 M3 12L21 12 M5.5 5.5C9 9 9 15 5.5 18.5 M18.5 5.5C15 9 15 15 18.5 18.5",
            LIVE = "S2 M6 6C3 9 3 15 6 18 M18 6C21 9 21 15 18 18 F O12 12 3.4",
            PERSON = "O12 7.5 4.5 M3 21C3 11.5 21 11.5 21 21Z",
            STAR = "M12 2L15 9L22 9.5L16.5 14L18.5 21L12 17L5.5 21L7.5 14L2 9.5L9 9Z",
            LOCK = "M5 10L19 10L19 21L5 21Z S2.2 M8 10C7 1.5 17 1.5 16 10",
            TRASH = "M4 5L9 5L10 3L14 3L15 5L20 5L20 7L4 7Z M6 8L18 8L17 21L7 21Z",
            REFRESH = "S2.4 M18.5 8C14.5 1.5 5 5 5 12C5 19 14.5 22 18.5 15.5 M19.5 3L19 9L13 8.5",
            CHECK = "S3 M4 12.5L9.5 18L20 6",
            SPEAKER = "M3 9L7 9L13 4L13 20L7 15L3 15Z S2 M16 9C18 11 18 13 16 15 M18.5 6C22 10 22 14 18.5 18";

    private final Path fill = new Path(), stroke = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    private float width = 2;

    Icons(String spec, int color, int sizePx) {
        size = sizePx;
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.SQUARE);
        boolean stroking = false;
        int i = 0;
        float x = 0, y = 0;
        while (i < spec.length()) {
            char c = spec.charAt(i++);
            if (c == ' ') continue;
            if (c == 'F') { stroking = false; continue; }
            Path p = stroking ? stroke : fill;
            if (c == 'Z') { p.close(); continue; }
            int j = i;
            while (j < spec.length() && !Character.isLetter(spec.charAt(j))) j++;
            String[] n = spec.substring(i, j).trim().split(" ");
            float[] v = new float[n.length];
            for (int k = 0; k < n.length; k++) v[k] = Float.parseFloat(n[k]);
            i = j;
            if (c == 'S') { stroking = true; width = v[0]; }
            if (c == 'M') p.moveTo(v[0], v[1]);
            if (c == 'L') p.lineTo(v[0], v[1]);
            if (c == 'C') p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]);
            if (c == 'O') p.addCircle(v[0], v[1], v[2], Path.Direction.CW);
        }
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        c.save();
        c.translate(b.left, b.top);
        float s = Math.min(b.width(), b.height()) / 24f;
        c.scale(s, s);
        paint.setStyle(Paint.Style.FILL);
        c.drawPath(fill, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        c.drawPath(stroke, paint);
        c.restore();
    }
    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public void setAlpha(int a) { paint.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
