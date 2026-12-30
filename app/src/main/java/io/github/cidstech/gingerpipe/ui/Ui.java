package io.github.cidstech.gingerpipe.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.R;

/** Colours and view-building shorthand. */
final class Ui {
    static final int RED = 0xffcc181e, GUIDE = 0xff2b2b2b, MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static int bg, card, edge, bar, barEdge, text, dim, icon, press;
    private Ui() {}

    static void theme(Activity a) {
        boolean d = Prefs.dark();
        a.setTheme(d ? R.style.AppTheme_Dark : R.style.AppTheme);
        bg = d ? 0xff181818 : 0xffe6e6e6;
        card = d ? 0xff262626 : 0xffffffff;
        edge = d ? 0xff0f0f0f : 0xffcccccc;
        bar = d ? 0xff222222 : 0xfff1f1f1;
        barEdge = d ? 0xff000000 : 0xffc3c3c3;
        text = d ? 0xffeeeeee : 0xff222222;
        dim = d ? 0xff9a9a9a : 0xff767676;
        icon = d ? 0xffcccccc : 0xff666666;
        press = d ? 0x33ffffff : 0x2233b5e5;
    }

    static int dp(float v) { return Math.round(v * App.ctx().getResources().getDisplayMetrics().density); }
    static int widthDp(Context c) { return Math.round(c.getResources().getDisplayMetrics().widthPixels / c.getResources().getDisplayMetrics().density); }
    static int heightDp(Context c) { return Math.round(c.getResources().getDisplayMetrics().heightPixels / c.getResources().getDisplayMetrics().density); }
    static boolean tablet(Context c) { return Math.min(widthDp(c), heightDp(c)) >= 560; }
    static boolean landscape(Context c) { return c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }
    static TextView bold(TextView t) { t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
    static TextView lines(TextView t, int n) { t.setMaxLines(n); t.setEllipsize(TextUtils.TruncateAt.END); if (n == 1) t.setSingleLine(); return t; }

    /** Transparent, with the blue Holo glow on press and focus. */
    static Drawable touch(int normal) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, new LayerDrawable(new Drawable[]{new ColorDrawable(normal), new ColorDrawable(0x6633b5e5)}));
        s.addState(new int[]{android.R.attr.state_focused}, new LayerDrawable(new Drawable[]{new ColorDrawable(normal), new ColorDrawable(0x5533b5e5)}));
        s.addState(new int[]{}, new ColorDrawable(normal));
        return s;
    }
    /** Card with a one-pixel bottom edge. */
    static Drawable card() {
        LayerDrawable l = new LayerDrawable(new Drawable[]{new ColorDrawable(edge), touch(card)});
        l.setLayerInset(1, 0, 0, 0, Math.max(1, dp(1)));
        return l;
    }

    /** Bar along one edge, marking the selected tab or guide entry. */
    private static final class Marker extends Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint();
        private final boolean left;
        private final int thickness;
        Marker(boolean left, int color, int thickness) { this.left = left; this.thickness = thickness; paint.setColor(color); }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            if (left) c.drawRect(b.left, b.top, b.left + thickness, b.bottom, paint);
            else c.drawRect(b.left, b.bottom - thickness, b.right, b.bottom, paint);
        }
        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { paint.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
    static Drawable guideEntry(boolean selected) {
        return selected ? new LayerDrawable(new Drawable[]{touch(0xff3d3d3d), new Marker(true, RED, dp(4))}) : touch(0);
    }

    static TextView tab(Context c, String label, View.OnClickListener l) {
        TextView t = flat(c, label.toUpperCase(), 0, dim, l);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        select(t, false);
        return t;
    }
    static void select(TextView tab, boolean on) {
        tab.setTextColor(on ? text : dim);
        tab.setBackgroundDrawable(new LayerDrawable(new Drawable[]{touch(0), new Marker(false, on ? RED : edge, dp(on ? 4 : 1))}));
        tab.setPadding(dp(16), 0, dp(16), 0);
    }

    static ImageView button(Context c, String icon, int color, String label, View.OnClickListener l) {
        ImageView b = new ImageView(c);
        b.setImageDrawable(new Icons(icon, color, dp(24)));
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setBackgroundDrawable(touch(0));
        b.setContentDescription(label);
        b.setFocusable(true);
        b.setOnClickListener(l);
        return b;
    }
    static TextView flat(Context c, String label, int fill, int color, View.OnClickListener l) {
        TextView t = bold(text(c, label, 13, color));
        t.setBackgroundDrawable(touch(fill));
        t.setPadding(dp(14), dp(9), dp(14), dp(9));
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout column(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout.LayoutParams lin(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lin(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    static FrameLayout.LayoutParams frame(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    static void place(FrameLayout parent, View v, int gravity, int l, int t, int r, int b) {
        FrameLayout.LayoutParams p = frame(WRAP, WRAP, gravity);
        p.setMargins(l, t, r, b);
        parent.addView(v, p);
    }

    static void toast(String s) { Toast.makeText(App.ctx(), s, Toast.LENGTH_SHORT).show(); }

    static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
