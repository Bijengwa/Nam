package com.example.nam;

import android.content.Context;
import android.widget.Toast;

import java.util.Calendar;

/**
 * One tap, no form: an Intimacy entry at this exact time for the partner shown now, marked
 * "details pending" so the details can be filled in later.
 */
public final class QuickLog {
    private QuickLog() {}

    public static Encounter add(Context c) {
        Calendar now = Calendar.getInstance();
        Encounter e = new Encounter(CycleLogic.today(), now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE), Encounter.PROT_NONE, null);
        e.pending = true;
        AppData d = Store.data(c);
        d.enc.add(e);
        d.sortEnc();
        Store.save(c);
        return e;
    }

    public static void undo(Context c, Encounter e) {
        Store.data(c).enc.remove(e);
        Store.save(c);
    }

    /** From the shortcut or the tile: works without the secret word and shows only "Saved.". */
    static void addQuietly(Context c) {
        add(c);
        Toast.makeText(c.getApplicationContext(), R.string.quick_saved, Toast.LENGTH_SHORT).show();
    }
}
