package io.github.cidstech.gingerpipe.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.media.SponsorBlock;
import io.github.cidstech.gingerpipe.yt.Watch;

/** The scrubber: buffered range, chapter gaps, skip segments and the round red handle. */
final class SeekLine extends View {
    interface Listener { void onScrub(long ms, boolean done); }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long duration, position, buffered;
    private boolean dragging;
    List<Watch.Chapter> chapters = new ArrayList<>();
    List<SponsorBlock.Segment> segments = new ArrayList<>();
    Listener listener;

    SeekLine(Context c) { super(c); setFocusable(true); }

    void set(long pos, long buf, long dur) {
        if (!dragging) position = pos;
        buffered = buf; duration = dur;
        invalidate();
    }
    boolean dragging() { return dragging; }

    private float x(long ms) { int pad = Ui.dp(8); return pad + (getWidth() - 2 * pad) * (duration <= 0 ? 0 : Math.min(1f, ms / (float) duration)); }

    @Override protected void onDraw(Canvas c) {
        float y = getHeight() / 2f, h = Ui.dp(isFocused() || dragging ? 2.5f : 1.5f);
        p.setColor(0x66ffffff); c.drawRect(x(0), y - h, x(duration), y + h, p);
        p.setColor(0x99ffffff); c.drawRect(x(0), y - h, x(buffered), y + h, p);
        p.setColor(Ui.RED); c.drawRect(x(0), y - h, x(position), y + h, p);
        p.setColor(0xff00c853);
        for (SponsorBlock.Segment s : segments) c.drawRect(x(s.from), y - h, x(s.to), y + h, p);
        p.setColor(0xff000000);
        for (Watch.Chapter k : chapters) if (k.startMs > 0) c.drawRect(x(k.startMs) - Ui.dp(1), y - h, x(k.startMs) + Ui.dp(1), y + h, p);
        p.setColor(Ui.RED); c.drawCircle(x(position), y, Ui.dp(isFocused() || dragging ? 9 : 6.5f), p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (duration <= 0) return false;
        int pad = Ui.dp(8);
        position = (long) (Math.max(0, Math.min(1, (e.getX() - pad) / (getWidth() - 2 * pad))) * duration);
        int a = e.getAction();
        dragging = a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE;
        if (a == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        if (listener != null && a != MotionEvent.ACTION_CANCEL) listener.onScrub(position, !dragging);
        invalidate();
        return true;
    }

    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (duration > 0 && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            long step = Math.max(5000, duration / 100) * (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            position = Math.max(0, Math.min(duration, position + step));
            if (listener != null) listener.onScrub(position, true);
            invalidate();
            return true;
        }
        return super.onKeyDown(k, e);
    }
}
