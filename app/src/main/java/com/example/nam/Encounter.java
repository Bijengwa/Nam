package com.example.nam;

import android.content.Context;
import android.text.format.DateFormat;

import java.util.Locale;

/** One entry in the private "Intimacy" log: a day, a time of day, and optional details. */
public final class Encounter {
    public static final int PROT_NONE = 0;   // not said
    public static final int PROT_YES = 1;    // protected
    public static final int PROT_NO = 2;     // unprotected

    public int day;       // same day numbers as everything else (CycleLogic)
    public int minute;    // minutes after midnight, 0..1439
    public int prot = PROT_NONE;
    public String note;

    public Encounter(int day, int minute, int prot, String note) {
        this.day = day;
        this.minute = Math.max(0, Math.min(1439, minute));
        this.prot = prot;
        this.note = note;
    }

    /** Sort key: later entries have a bigger number. */
    public long key() { return day * 1440L + minute; }

    public boolean hasNote() { return note != null && !note.trim().isEmpty(); }

    public String protText() {
        return prot == PROT_YES ? "Protected" : prot == PROT_NO ? "Unprotected" : null;
    }

    /** "21:30" in the phone's 24-hour setting, or "9:30 PM" otherwise. */
    public static String timeText(Context c, int minute) {
        int h = minute / 60, m = minute % 60;
        if (DateFormat.is24HourFormat(c)) return String.format(Locale.ENGLISH, "%02d:%02d", h, m);
        return String.format(Locale.ENGLISH, "%d:%02d %s", h % 12 == 0 ? 12 : h % 12, m, h < 12 ? "AM" : "PM");
    }

    /** "21:30" always, for saving. */
    public static String saveTime(int minute) {
        return String.format(Locale.ENGLISH, "%02d:%02d", minute / 60, minute % 60);
    }

    /** Returns minutes after midnight, or -1 when the text is not "HH:mm". */
    public static int parseTime(String s) {
        if (s == null || !s.matches("\\d{1,2}:\\d\\d")) return -1;
        String[] p = s.split(":");
        int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]);
        return h < 24 && m < 60 ? h * 60 + m : -1;
    }
}
