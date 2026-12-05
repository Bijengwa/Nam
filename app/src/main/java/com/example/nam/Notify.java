package com.example.nam;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.DrawableRes;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

/**
 * Every notification of the app. They all say the same vague line. Only the small icon
 * (an abstract shape) tells them apart, so nothing about the topic ever shows on a lock screen.
 */
public final class Notify {
    /** The only text any notification ever shows. */
    public static final String TEXT = "Something is going down";

    public static final int LOG = 1, WINDOW = 2, PERIOD = 3;
    private static final String CHANNEL = "general";

    private Notify() {}

    @DrawableRes
    public static int icon(int type) {
        return type == WINDOW ? R.drawable.ic_notif_window : type == PERIOD ? R.drawable.ic_notif_period : R.drawable.ic_notif_log;
    }

    public static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(c).areNotificationsEnabled();
    }

    public static void show(Context c, int type) {
        if (!allowed(c)) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Alerts", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setLockscreenVisibility(android.app.Notification.VISIBILITY_SECRET);
            ch.setShowBadge(false);
            c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        // Opens the app through the splash and word screens like any other start.
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, SplashActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(icon(type))
                .setContentTitle(TEXT)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(open);
        try {
            NotificationManagerCompat.from(c).notify(type, b.build());
        } catch (SecurityException ignored) {
            // permission was taken away in the meantime
        }
    }
}
