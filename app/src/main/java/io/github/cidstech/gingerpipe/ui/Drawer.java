package io.github.cidstech.gingerpipe.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Scroller;

/** Content with a guide that slides in from the left; the guide stays put on wide screens. */
final class Drawer extends ViewGroup {
    private final View content, guide;
    private final Scroller scroller;
    private int offset;              // visible width of the guide
    private float downX, downY;
    private boolean dragging, fixed;
    private int startOffset;

    Drawer(Context c, View content, View guide) {
        super(c);
        this.content = content; this.guide = guide;
        scroller = new Scroller(c);
        addView(content);
        addView(guide);
        setFocusable(false);
    }

    boolean fixed() { return fixed; }
    boolean isOpen() { return !fixed && offset > 0; }
    void toggle() { slide(offset == 0); }
    void close() { if (!fixed && offset > 0) slide(false); }
    private void slide(boolean open) {
        scroller.startScroll(offset, 0, (open ? guide.getMeasuredWidth() : 0) - offset, 0, 220);
        if (open && !isInTouchMode()) guide.requestFocus();
        invalidate();
    }
    @Override public void computeScroll() { if (!fixed && scroller.computeScrollOffset()) move(scroller.getCurrX()); }
    private void move(int x) {
        offset = Math.max(0, Math.min(guide.getMeasuredWidth(), x));
        place();
        invalidate();
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        fixed = w >= Ui.dp(900);
        int gw = Math.min(Ui.dp(fixed ? 230 : 280), w * 85 / 100);
        guide.measure(MeasureSpec.makeMeasureSpec(gw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        content.measure(MeasureSpec.makeMeasureSpec(fixed ? w - gw : w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        setMeasuredDimension(w, h);
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        int gw = guide.getMeasuredWidth();
        if (fixed) offset = 0; else offset = Math.min(offset, gw);
        content.layout(fixed ? gw : 0, 0, fixed ? r - l : content.getMeasuredWidth(), b - t);
        place();
    }
    private void place() {
        int gw = guide.getMeasuredWidth();
        guide.layout(fixed ? 0 : offset - gw, 0, fixed ? gw : offset, getHeight());
        // Off-screen views must not catch a remote's focus.
        guide.setVisibility(fixed || offset > 0 ? VISIBLE : INVISIBLE);
    }

    @Override protected boolean drawChild(Canvas c, View v, long t) {
        boolean r = super.drawChild(c, v, t);
        if (v == content && !fixed && offset > 0) c.drawColor((offset * 0x99 / Math.max(1, guide.getMeasuredWidth())) << 24);
        return r;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (fixed) return false;
        if (e.getAction() == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); startOffset = offset; dragging = false; return offset > 0 && downX > offset; }
        if (e.getAction() == MotionEvent.ACTION_MOVE) {
            float dx = e.getX() - downX;
            if (Math.abs(dx) > Ui.dp(12) && Math.abs(dx) > Math.abs(e.getY() - downY) * 1.5f && (offset > 0 || downX < Ui.dp(20))) { dragging = true; return true; }
        }
        return false;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (fixed) return false;
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN: return offset > 0 || e.getX() < Ui.dp(20);
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - downX) > Ui.dp(8)) dragging = true;
                if (dragging) move((int) (startOffset + e.getX() - downX));
                return true;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                slide(dragging && offset > guide.getMeasuredWidth() / 2);
                return true;
            default: return true;
        }
    }
}
