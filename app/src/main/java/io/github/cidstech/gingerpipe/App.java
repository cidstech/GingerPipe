package io.github.cidstech.gingerpipe;

import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.cidstech.gingerpipe.net.Tls;

public final class App extends Application {
    public static final String TAG = "GingerPipe";
    private static App instance;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        Prefs.init(this);
        Tls.install(this);
    }

    public static Context ctx() { return instance; }

    public interface Result<T> { void done(T value, Exception error); }

    /** Runs work off the main thread and hands the result (or the failure) back on it. */
    public static <T> void bg(final Callable<T> work, final Result<T> then) {
        POOL.execute(() -> {
            T value = null;
            Exception error = null;
            try {
                value = work.call();
            } catch (Exception e) {
                error = e;
                Log.w(TAG, "background task failed", e);
            } catch (OutOfMemoryError e) {
                error = new Exception("Out of memory");
                Log.w(TAG, "background task ran out of memory", e);
            }
            final T v = value;
            final Exception x = error;
            if (then != null) MAIN.post(() -> then.done(v, x));
        });
    }

    public static void ui(Runnable r) { MAIN.post(r); }
    public static void uiLater(Runnable r, long ms) { MAIN.postDelayed(r, ms); }
    public static void cancel(Runnable r) { MAIN.removeCallbacks(r); }
}
