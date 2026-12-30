package io.github.cidstech.gingerpipe;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.preference.PreferenceManager;

import java.util.Locale;

/** Typed access to everything in res/xml/settings.xml, plus a little private state. */
public final class Prefs {
    private static SharedPreferences sp;
    private Prefs() {}

    static void init(Context c) { sp = PreferenceManager.getDefaultSharedPreferences(c); }
    public static SharedPreferences raw() { return sp; }

    public static boolean on(String key, boolean def) { return sp.getBoolean(key, def); }
    public static String str(String key, String def) { return sp.getString(key, def); }
    public static int num(String key, int def) {
        try { return Integer.parseInt(sp.getString(key, String.valueOf(def))); }
        catch (Exception e) { return def; }
    }
    public static void put(String key, String value) {
        SharedPreferences.Editor e = sp.edit();
        if (value == null) e.remove(key); else e.putString(key, value);
        e.commit();
    }
    public static void put(String key, boolean value) { sp.edit().putBoolean(key, value).commit(); }

    public static boolean dark() { return "dark".equals(str("theme", "light")); }

    public static boolean onWifi() {
        try {
            ConnectivityManager cm = (ConnectivityManager) App.ctx().getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo n = cm.getActiveNetworkInfo();
            return n == null || n.getType() != ConnectivityManager.TYPE_MOBILE;
        } catch (Exception e) { return true; }
    }

    /** Preferred height for the current network; 0 means automatic. */
    public static int quality() {
        return onWifi() ? num("quality_wifi", 0) : num("quality_mobile", 360);
    }

    public static String language() {
        String l = str("content_language", "");
        if (l.length() > 0) return l;
        Locale d = Locale.getDefault();
        String lang = d.getLanguage();
        // Java kept the pre-1989 ISO codes for these for a very long time.
        if ("iw".equals(lang)) lang = "he";
        if ("in".equals(lang)) lang = "id";
        if ("ji".equals(lang)) lang = "yi";
        return lang.length() == 0 ? "en" : lang;
    }

    public static String country() {
        String c = str("content_country", "");
        if (c.length() == 2) return c;
        c = Locale.getDefault().getCountry();
        return c.length() == 2 ? c : "US";
    }

    public static boolean systemPlayer() {
        return Build.VERSION.SDK_INT < 16 || on("system_player", false);
    }
}
