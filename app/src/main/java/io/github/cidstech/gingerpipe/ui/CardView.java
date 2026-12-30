package io.github.cidstech.gingerpipe.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.cidstech.gingerpipe.yt.Item;

/** One video, channel or playlist, as a tall card or a compact row. */
final class CardView extends LinearLayout {
    private final Thumb thumb;
    private final TextView title, sub, info, badge;
    private final ImageView more;
    final boolean compact;

    /** 16:9 picture with a duration badge and a watched bar. */
    static final class Thumb extends FrameLayout {
        final ImageView image;
        int watched;
        private final Paint paint = new Paint();
        Thumb(Context c) {
            super(c);
            image = new ImageView(c);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(image, Ui.frame(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
            setBackgroundColor(0xff3a3a3a);
        }
        @Override protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(width * 9 / 16, MeasureSpec.EXACTLY));
        }
        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            if (watched <= 0) return;
            paint.setColor(0xaa000000);
            c.drawRect(0, getHeight() - Ui.dp(4), getWidth(), getHeight(), paint);
            paint.setColor(Ui.RED);
            c.drawRect(0, getHeight() - Ui.dp(4), getWidth() * Math.min(100, watched) / 100f, getHeight(), paint);
        }
    }

    CardView(Context c, boolean compact) {
        super(c);
        this.compact = compact;
        setOrientation(compact ? HORIZONTAL : VERTICAL);
        setBackgroundDrawable(Ui.card());
        setFocusable(true);
        thumb = new Thumb(c);
        badge = Ui.bold(Ui.text(c, "", 11, 0xffffffff));
        badge.setBackgroundColor(0xcc000000);
        badge.setPadding(Ui.dp(4), Ui.dp(1), Ui.dp(4), Ui.dp(1));
        LayoutParamsFix.margins(thumb, badge, Gravity.RIGHT | Gravity.BOTTOM, 0, 0, Ui.dp(4), Ui.dp(6));
        title = Ui.lines(Ui.text(c, "", compact ? 14 : 15, Ui.text), 2);
        sub = Ui.lines(Ui.text(c, "", 12, Ui.dim), 1);
        info = Ui.lines(Ui.text(c, "", 12, Ui.dim), 1);
        LinearLayout words = Ui.column(c);
        words.addView(title);
        words.addView(sub);
        words.addView(info);
        more = Ui.button(c, Icons.MORE, Ui.icon, "More options", null);
        LinearLayout foot = Ui.row(c);
        foot.setGravity(Gravity.TOP);
        if (compact) {
            addView(thumb, Ui.lin(Ui.dp(Ui.widthDp(c) < 340 ? 116 : 144), Ui.WRAP));
            words.setPadding(Ui.dp(10), Ui.dp(6), 0, Ui.dp(4));
            foot.addView(words, Ui.lin(0, Ui.WRAP, 1));
            foot.addView(more, Ui.lin(Ui.dp(36), Ui.dp(44)));
            addView(foot, Ui.lin(0, Ui.WRAP, 1));
        } else {
            addView(thumb, Ui.lin(Ui.MATCH, Ui.WRAP));
            words.setPadding(Ui.dp(10), Ui.dp(8), 0, Ui.dp(10));
            title.setMinLines(2);
            foot.addView(words, Ui.lin(0, Ui.WRAP, 1));
            foot.addView(more, Ui.lin(Ui.dp(40), Ui.dp(48)));
            addView(foot, Ui.lin(Ui.MATCH, Ui.WRAP));
        }
    }

    void bind(final Item i, final MainActivity a, int widthPx) {
        title.setText(i.title);
        boolean channel = i.type == Item.CHANNEL;
        sub.setText(i.channel);
        sub.setVisibility(i.channel == null ? GONE : VISIBLE);
        info.setText(i.info);
        info.setVisibility(i.info == null ? GONE : VISIBLE);
        badge.setText(i.badge);
        badge.setVisibility(i.badge == null ? GONE : VISIBLE);
        badge.setBackgroundColor(i.live ? Ui.RED : 0xcc000000);
        thumb.watched = i.watchedPercent;
        thumb.image.setScaleType(channel ? ImageView.ScaleType.CENTER_INSIDE : ImageView.ScaleType.CENTER_CROP);
        if (channel) Images.avatar(thumb.image, i.thumb, Ui.dp(88)); else Images.thumb(thumb.image, i, widthPx);
        thumb.invalidate();
        setOnClickListener(v -> a.open(i));
        OnLongClickListener menu = v -> { Menus.item(a, i); return true; };
        setOnLongClickListener(menu);
        more.setOnClickListener(v -> Menus.item(a, i));
        more.setFocusable(false);   // remotes use long-press instead, which keeps grid navigation simple
        setContentDescription(i.title + (i.channel == null ? "" : ", " + i.channel) + (i.badge == null ? "" : ", " + i.badge));
    }

    /** Adds a child to a frame with margins in one line. */
    static final class LayoutParamsFix {
        static void margins(FrameLayout parent, View v, int gravity, int l, int t, int r, int b) {
            FrameLayout.LayoutParams p = Ui.frame(Ui.WRAP, Ui.WRAP, gravity);
            p.setMargins(l, t, r, b);
            parent.addView(v, p);
        }
    }
}
