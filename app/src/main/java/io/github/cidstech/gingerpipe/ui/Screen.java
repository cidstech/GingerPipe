package io.github.cidstech.gingerpipe.ui;

import android.widget.FrameLayout;

/** One page inside the main window. */
abstract class Screen extends FrameLayout {
    final MainActivity main;
    Screen(MainActivity a) { super(a); main = a; setBackgroundColor(Ui.bg); }
    abstract String title();
    /** Reload from the source. */
    void refresh() {}
    void shown() {}
    void hidden() {}
    /** True on the pages reached from the guide, which show the menu icon rather than an arrow. */
    boolean root() { return false; }
}
