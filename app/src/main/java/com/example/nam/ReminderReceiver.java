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
        int t = CycleLogic.today();
        // each partner's own events and switches; the text is always the same discreet line
        for (Cloud.Partner p : Cloud.spaces(c)) {
            String sp = p.coupleId;
            AppData d = Store.dataOf(c, sp);
            if (Reminders.ACTION_LOG.equals(a)) {
                // Only nudge when nothing was logged today.
                if (Reminders.on(c, Reminders.K_LOG, sp) && d.encOn(t).isEmpty() && !d.logs.containsKey(t)) Notify.show(c, Notify.LOG);
            } else if (Reminders.ACTION_CHECK.equals(a)) {
                CycleLogic.Result r = CycleLogic.calc(d, t);
                if (Reminders.on(c, Reminders.K_WINDOW, sp) && CycleLogic.inFertileWindow(r, t) && !CycleLogic.inFertileWindow(r, t - 1)) {
                    Notify.show(c, Notify.WINDOW);
                }
                if (Reminders.on(c, Reminders.K_PERIOD, sp) && r.hasData() && !r.inPeriod && r.next == t) {
                    Notify.show(c, Notify.PERIOD);
                }
            }
        }
    }
}
