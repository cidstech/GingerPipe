package io.github.cidstech.gingerpipe.media;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import io.github.cidstech.gingerpipe.R;
import io.github.cidstech.gingerpipe.ui.MainActivity;

/** Notifications across fourteen years of incompatible notification APIs. */
final class Notices {
    private Notices() {}

    static PendingIntent open(Context c, String action) {
        return PendingIntent.getActivity(c, action.hashCode(), new Intent(c, MainActivity.class).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** actions: {icon, label, PendingIntent}... shown where the platform supports buttons. */
    static Notification build(Context c, String channel, String title, String text, PendingIntent tap, boolean ongoing, int progress, Object[]... actions) {
        if (Build.VERSION.SDK_INT < 11) {
            Notification n = new Notification(R.drawable.ic_stat, title, System.currentTimeMillis());
            if (ongoing) n.flags |= Notification.FLAG_ONGOING_EVENT | Notification.FLAG_NO_CLEAR; else n.flags |= Notification.FLAG_AUTO_CANCEL;
            try {
                // Removed from the SDK in API 23, still present on the devices that need it.
                Notification.class.getMethod("setLatestEventInfo", Context.class, CharSequence.class, CharSequence.class, PendingIntent.class).invoke(n, c, title, text, tap);
            } catch (Exception ignored) { }
            return n;
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(channel, channel, NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(c, channel);
        } else b = new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setContentIntent(tap).setOngoing(ongoing).setAutoCancel(!ongoing);
        if (Build.VERSION.SDK_INT >= 14 && progress >= 0) b.setProgress(100, progress, progress == 0);
        if (Build.VERSION.SDK_INT >= 16) for (Object[] a : actions) b.addAction((Integer) a[0], (String) a[1], (PendingIntent) a[2]);
        if (Build.VERSION.SDK_INT >= 21) {
            b.setVisibility(Notification.VISIBILITY_PUBLIC).setColor(0xffcc181e);
            if (actions.length > 0) b.setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0));
        }
        return Build.VERSION.SDK_INT >= 16 ? b.build() : b.getNotification();
    }
}
