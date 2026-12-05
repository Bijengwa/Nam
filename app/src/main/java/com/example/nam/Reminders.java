package com.example.nam;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;

/**
 * Two daily, inexact alarms (no special alarm permission needed):
 * 21:00 "log reminder", and 09:00 "check": window starts today / period expected today.
 */
public final class Reminders {
    public static final String ACTION_LOG = "com.example.nam.REMIND_LOG";
    public static final String ACTION_CHECK = "com.example.nam.REMIND_CHECK";
    public static final String K_LOG = "rem_log", K_WINDOW = "rem_window", K_PERIOD = "rem_period";

    private Reminders() {}

    /** The switch of one reminder for one space (each partner has her own switches). */
    public static String key(String base, String space) {
        return Store.LOCAL.equals(space) ? base : base + "@" + space;
    }

    public static boolean on(Context c, String base, String space) { return Store.flag(c, key(base, space)); }

    /** Set the alarms to match the switches. Safe to call as often as you like. */
    public static void schedule(Context c) {
        boolean log = false, check = false;
        for (Cloud.Partner p : Cloud.spaces(c)) {
            log |= on(c, K_LOG, p.coupleId);
            check |= on(c, K_WINDOW, p.coupleId) || on(c, K_PERIOD, p.coupleId);
        }
        set(c, ACTION_LOG, 1, 21, log);
        set(c, ACTION_CHECK, 2, 9, check);
    }

    private static void set(Context c, String action, int code, int hour, boolean on) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        Intent i = new Intent(c, ReminderReceiver.class).setAction(action);
        PendingIntent pi = PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (!on) return;
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, hour);
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1);
        am.setInexactRepeating(AlarmManager.RTC, t.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
    }
}
