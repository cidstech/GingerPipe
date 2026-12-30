package io.github.cidstech.gingerpipe.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;

import io.github.cidstech.gingerpipe.BuildConfig;
import io.github.cidstech.gingerpipe.Prefs;
import io.github.cidstech.gingerpipe.R;
import io.github.cidstech.gingerpipe.data.Db;
import io.github.cidstech.gingerpipe.net.Tls;

/** Everything adjustable. The list itself is res/xml/settings.xml. */
@SuppressWarnings("deprecation") // the fragment-based replacement needs Android 3.0
public final class SettingsActivity extends PreferenceActivity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String REPO = "https://github.com/cidstech/GingerPipe";

    @Override protected void onCreate(Bundle b) {
        setTheme(Prefs.dark() ? R.style.SettingsTheme_Dark : R.style.SettingsTheme);
        super.onCreate(b);
        addPreferencesFromResource(R.xml.settings);
        summaries(getPreferenceScreen());
        click("clear_history", () -> { Db.get().clearHistory(); Ui.toast("Watch history cleared"); });
        click("clear_searches", () -> { Db.get().clearSearches(); Ui.toast("Search history cleared"); });
        click("clear_images", () -> { Images.clear(); Ui.toast("Image cache cleared"); });
        click("about_source", () -> web(REPO));
        click("about_issue", () -> web(REPO + "/issues"));
        findPreference("about_version").setSummary(BuildConfig.VERSION_NAME + " · Android " + Build.VERSION.RELEASE + " · " + Build.CPU_ABI + " · TLS: " + Tls.description);
        if (Build.VERSION.SDK_INT < 16) {
            Preference p = findPreference("system_player");
            p.setEnabled(false);
            p.setSummary("Always used on this Android version");
        }
    }
    private void web(String u) { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { Ui.toast(u); } }
    private void click(String key, final Runnable r) { findPreference(key).setOnPreferenceClickListener(p -> { r.run(); return true; }); }

    private void summaries(PreferenceGroup g) {
        for (int i = 0; i < g.getPreferenceCount(); i++) {
            Preference p = g.getPreference(i);
            if (p instanceof PreferenceGroup) summaries((PreferenceGroup) p); else summary(p);
        }
    }
    private void summary(Preference p) {
        if (p instanceof ListPreference) p.setSummary(String.valueOf(((ListPreference) p).getEntry()).replace("%", "%%"));
        if (p instanceof EditTextPreference && "download_folder".equals(p.getKey()))
            p.setSummary(io.github.cidstech.gingerpipe.media.DownloadService.folder().getPath());
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences s, String key) { Preference p = key == null ? null : findPreference(key); if (p != null) summary(p); }
    @Override protected void onResume() { super.onResume(); Prefs.raw().registerOnSharedPreferenceChangeListener(this); }
    @Override protected void onPause() { super.onPause(); Prefs.raw().unregisterOnSharedPreferenceChangeListener(this); }
}
