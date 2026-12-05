package com.example.nam;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Wakes up for the daily alarms (and re-sets them after a restart of the phone). */
public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            Reminders.schedule(c);
            return;
        }
        AppData d = Store.data(c);
        int t = CycleLogic.today();
        if (Reminders.ACTION_LOG.equals(a)) {
            // Only nudge when nothing was logged today.
            if (Store.flag(c, Reminders.K_LOG) && d.encOn(t).isEmpty() && !d.logs.containsKey(t)) Notify.show(c, Notify.LOG);
        } else if (Reminders.ACTION_CHECK.equals(a)) {
            CycleLogic.Result r = CycleLogic.calc(d, t);
            if (Store.flag(c, Reminders.K_WINDOW) && CycleLogic.inFertileWindow(r, t) && !CycleLogic.inFertileWindow(r, t - 1)) {
                Notify.show(c, Notify.WINDOW);
            }
            if (Store.flag(c, Reminders.K_PERIOD) && r.hasData() && !r.inPeriod && r.next == t) {
                Notify.show(c, Notify.PERIOD);
            }
        }
    }
}
