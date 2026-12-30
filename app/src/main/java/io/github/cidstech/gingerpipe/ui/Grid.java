package io.github.cidstech.gingerpipe.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import io.github.cidstech.gingerpipe.yt.Item;

/** Lays items out in as many columns as fit, with full-width headings in between. */
final class Grid extends BaseAdapter {
    private final MainActivity a;
    final List<Item> items = new ArrayList<>();
    private final List<int[]> rows = new ArrayList<>(); // {first item, count}
    private int columns = 1, widthPx;
    private boolean compact;

    Grid(MainActivity a) { this.a = a; }

    void layout(int widthPx, boolean compact) {
        int w = Math.max(1, widthPx), min = Ui.dp(compact ? 330 : 230);
        int n = Math.max(1, w / min);
        if (n == columns && w == this.widthPx && compact == this.compact) return;
        columns = n; this.widthPx = w; this.compact = compact;
        rebuild();
    }
    void set(List<Item> l) { items.clear(); items.addAll(l); rebuild(); }
    void add(List<Item> l) { items.addAll(l); rebuild(); }

    private void rebuild() {
        rows.clear();
        for (int i = 0; i < items.size(); ) {
            if (items.get(i).type == Item.HEADER) { rows.add(new int[]{i++, 1}); continue; }
            int n = 0;
            while (n < columns && i + n < items.size() && items.get(i + n).type != Item.HEADER) n++;
            rows.add(new int[]{i, n});
            i += n;
        }
        notifyDataSetChanged();
    }

    @Override public int getCount() { return rows.size(); }
    @Override public Object getItem(int p) { return rows.get(p); }
    @Override public long getItemId(int p) { return p; }
    @Override public int getViewTypeCount() { return 2; }
    @Override public int getItemViewType(int p) { return items.get(rows.get(p)[0]).type == Item.HEADER ? 0 : 1; }
    @Override public boolean areAllItemsEnabled() { return false; }
    @Override public boolean isEnabled(int p) { return false; }

    @Override public View getView(int p, View old, ViewGroup parent) {
        int[] r = rows.get(p);
        if (getItemViewType(p) == 0) {
            TextView t = old instanceof TextView ? (TextView) old : Ui.bold(Ui.text(a, "", 13, Ui.dim));
            t.setText(items.get(r[0]).title == null ? "" : items.get(r[0]).title.toUpperCase());
            t.setPadding(Ui.dp(10), Ui.dp(16), Ui.dp(8), Ui.dp(6));
            return t;
        }
        int gap = Ui.dp(4);
        LinearLayout row = old instanceof LinearLayout ? (LinearLayout) old : null;
        if (row == null || row.getChildCount() != columns || ((CardView) row.getChildAt(0)).compact != compact) {
            row = new LinearLayout(a);
            row.setPadding(gap, gap, gap, gap);
            for (int i = 0; i < columns; i++) {
                LinearLayout.LayoutParams lp = Ui.lin(0, Ui.MATCH, 1);
                lp.setMargins(gap, 0, gap, 0);
                row.addView(new CardView(a, compact), lp);
            }
        }
        for (int i = 0; i < columns; i++) {
            CardView c = (CardView) row.getChildAt(i);
            c.setVisibility(i < r[1] ? View.VISIBLE : View.INVISIBLE);
            if (i < r[1]) c.bind(items.get(r[0] + i), a, compact ? Ui.dp(144) : widthPx / columns);
        }
        return row;
    }
}
