package com.example.nam;

import android.content.Context;
import android.text.format.DateFormat;

import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/** One entry in the private "Intimacy" log: a day, a time of day, and optional details. */
public final class Encounter {
    public static final int PROT_NONE = 0;   // not said
    public static final int PROT_YES = 1;    // protected
    public static final int PROT_NO = 2;     // unprotected

    public int day;       // same day numbers as everything else (CycleLogic)
    public int minute;    // minutes after midnight, 0..1439
    public int prot = PROT_NONE;

    public static final int PULL_NONE = 0;   // not said
    public static final int PULL_YES = 1;    // pulled out
    public static final int PULL_NO = 2;     // did not pull out
    public static final int PULL_NA = 3;     // not applicable
    public int pull = PULL_NONE;

    public static final int MED_NONE = 0;       // not said
    public static final int MED_NOTHING = 1;    // she took nothing
    public static final int MED_DAILY = 2;      // daily pill
    public static final int MED_EMERGENCY = 3;  // emergency pill
    public static final int MED_OTHER = 4;      // something else, see medText
    public int med = MED_NONE;
    public String medText;
    public String note;
    /** Offset from UTC (in minutes) of the phone's time zone when the entry was made, e.g. 180 for UTC+03:00. */
    public int tzMin;

    public Encounter(int day, int minute, int prot, String note) {
        this.day = day;
        this.minute = Math.max(0, Math.min(1439, minute));
        this.prot = prot;
        this.note = note;
        stampZone();
    }

    /**
     * Remember which time zone the day and time were typed in, so the entry always means one exact
     * moment (see epochMillis). Day and minute stay the wall-clock time the person typed.
     */
    public void stampZone() {
        java.util.Calendar u = CycleLogic.cal(day);
        TimeZone z = TimeZone.getDefault();
        GregorianCalendar g = new GregorianCalendar(z);
        g.clear();
        g.set(u.get(java.util.Calendar.YEAR), u.get(java.util.Calendar.MONTH), u.get(java.util.Calendar.DAY_OF_MONTH), minute / 60, minute % 60);
        tzMin = z.getOffset(g.getTimeInMillis()) / 60000;
    }

    /** The exact moment, in milliseconds since 1 Jan 1970 UTC. */
    public long epochMillis() { return day * 86_400_000L + minute * 60_000L - tzMin * 60_000L; }

    /** ISO 8601 with its offset, e.g. 2026-12-05T21:30:00+03:00. */
    public String isoWithOffset() {
        int a = Math.abs(tzMin);
        return CycleLogic.iso(day) + "T" + saveTime(minute) + ":00" + (tzMin < 0 ? "-" : "+")
                + String.format(Locale.ENGLISH, "%02d:%02d", a / 60, a % 60);
    }

    /** Reads the offset out of "...+03:00" or "...Z". Returns Integer.MIN_VALUE if there is none. */
    public static int parseOffset(String iso) {
        if (iso == null) return Integer.MIN_VALUE;
        if (iso.endsWith("Z")) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([+-])(\\d\\d):(\\d\\d)$").matcher(iso);
        if (!m.find()) return Integer.MIN_VALUE;
        int v = Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
        return m.group(1).equals("-") ? -v : v;
    }

    /** Sort key: later entries have a bigger number. */
    public long key() { return day * 1440L + minute; }

    public boolean hasNote() { return note != null && !note.trim().isEmpty(); }

    /** "Yes", "No", "Not applicable", or null when not said. */
    public String pullText() {
        return pull == PULL_YES ? "Yes" : pull == PULL_NO ? "No" : pull == PULL_NA ? "Not applicable" : null;
    }

    /** "None", "Daily pill", "Emergency pill", "Other" (with its text), or null when not said. */
    public String medLabel() {
        switch (med) {
            case MED_NOTHING: return "None";
            case MED_DAILY: return "Daily pill";
            case MED_EMERGENCY: return "Emergency pill";
            case MED_OTHER: return medText != null && !medText.trim().isEmpty() ? "Other: " + medText.trim() : "Other";
            default: return null;
        }
    }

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
