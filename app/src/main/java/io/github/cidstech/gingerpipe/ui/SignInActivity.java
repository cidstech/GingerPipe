package io.github.cidstech.gingerpipe.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.media.Player;
import io.github.cidstech.gingerpipe.yt.Auth;

/** Shows the TV-style activation code and waits for approval. */
public final class SignInActivity extends Activity {
    private TextView code, status, button;
    private Auth.Code current;
    private int generation;

    @Override protected void onCreate(Bundle b) {
        Ui.theme(this);
        super.onCreate(b);
        LinearLayout c = Ui.column(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(24), Ui.dp(32), Ui.dp(24), Ui.dp(32));
        c.addView(centered(Ui.bold(Ui.text(this, "Sign in to YouTube", 24, Ui.text))));
        c.addView(centered(Ui.text(this, "On a phone or computer, go to", 16, Ui.dim)));
        c.addView(centered(Ui.bold(Ui.text(this, "google.com/device", 22, Ui.RED))));
        c.addView(centered(Ui.text(this, "and enter this code:", 16, Ui.dim)));
        code = Ui.text(this, "…", 38, Ui.text);
        code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setPadding(Ui.dp(18), Ui.dp(12), Ui.dp(18), Ui.dp(12));
        code.setBackgroundColor(Ui.card);
        c.addView(centered(code));
        status = centered(Ui.text(this, "", 14, Ui.dim));
        c.addView(status);
        c.addView(Ui.flat(this, "Open the page on this device", Ui.RED, 0xffffffff, v -> {
            if (current == null) { begin(); return; }
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(current.url))); } catch (Exception e) { Ui.toast("No browser found. Use another device."); }
        }));
        button = (TextView) c.getChildAt(c.getChildCount() - 1);
        TextView fine = centered(Ui.text(this, "Google will say you are signing in to YouTube on TV. That is how GingerPipe connects: it never sees your password, and the sign-in stays on this device. "
                + "Unofficial apps are not endorsed by Google, so consider using a secondary account. You can remove access any time at myaccount.google.com/connections.", 12, Ui.dim));
        c.addView(fine);
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setBackgroundColor(Ui.bg);
        s.addView(c);
        setContentView(s);
        begin();
    }
    private TextView centered(TextView t) {
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = Ui.lin(Ui.WRAP, Ui.WRAP);
        p.setMargins(0, Ui.dp(8), 0, Ui.dp(10));
        t.setLayoutParams(p);
        return t;
    }

    private void begin() {
        final int gen = ++generation;
        current = null;
        code.setText("…");
        status.setText("Getting a code…");
        App.bg(Auth::begin, (c, e) -> {
            if (gen != generation) return;
            if (e != null) { fail(Player.friendly(e)); return; }
            current = c;
            code.setText(c.user);
            button.setText("Open the page on this device");
            status.setText("Waiting for you to approve…");
            wait(gen);
        });
    }
    private void fail(String m) { current = null; status.setText(m); button.setText("Get a new code"); }

    private void wait(final int gen) {
        App.uiLater(() -> {
            if (gen != generation || current == null) return;
            if (System.currentTimeMillis() > current.expiresAt) { fail("The code expired."); return; }
            final Auth.Code c = current;
            App.bg(() -> Auth.poll(c), (ok, e) -> {
                if (gen != generation) return;
                if (e instanceof java.net.UnknownHostException || e instanceof java.net.SocketTimeoutException) { wait(gen); return; }
                if (e != null) { fail(Player.friendly(e)); return; }
                if (!ok) { wait(gen); return; }
                Ui.toast("Signed in");
                finish();
            });
        }, current.interval * 1000L);
    }
    @Override protected void onDestroy() { super.onDestroy(); generation++; }
}
