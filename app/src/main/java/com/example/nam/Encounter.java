package com.example.nam;

import android.content.Context;
import android.text.format.DateFormat;

import org.json.JSONException;
import org.json.JSONObject;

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
    /** Stays the same for the life of the entry, so both phones know it is the same one. */
    public String id = java.util.UUID.randomUUID().toString();
    /** Logged with one tap: the details (protection, note, ...) are still to be filled in. */
    public boolean pending;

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

    /** Entries before this time (06:00) belong to the night that started the evening before. */
    public static final int NIGHT_ENDS = 6 * 60;

    /** The night this entry counts toward: 01:30 on Saturday is still Friday night. */
    public int night() { return minute < NIGHT_ENDS ? day - 1 : day; }

    /** True when the entry is after midnight but still counts toward the evening before. */
    public boolean afterMidnight() { return minute < NIGHT_ENDS; }

    /** "1st", "2nd", "3rd", "4th", ... */
    public static String ordinal(int n) {
        int t = n % 100;
        String suf = t >= 11 && t <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th";
        return n + suf;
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

    /** Same keys as in the backup ("intim" list). */
    public JSONObject toJson() throws JSONException {
        JSONObject j = new JSONObject();
        j.put("id", id);
        j.put("d", CycleLogic.iso(day));
        j.put("t", saveTime(minute));
        j.put("tz", tzMin);                    // offset in minutes of the zone the time was typed in
        j.put("at", isoWithOffset());          // the same moment as ISO 8601 with offset
        j.put("ms", epochMillis());            // and as milliseconds since 1970 (UTC)
        if (prot != PROT_NONE) j.put("prot", prot == PROT_YES ? "y" : "n");
        if (pull != PULL_NONE) j.put("pull", pull == PULL_YES ? "y" : pull == PULL_NO ? "n" : "na");
        if (med != MED_NONE) {
            j.put("med", med == MED_NOTHING ? "none" : med == MED_DAILY ? "daily" : med == MED_EMERGENCY ? "emergency" : "other");
            if (med == MED_OTHER && medText != null && !medText.trim().isEmpty()) j.put("medtxt", medText.trim());
        }
        if (hasNote()) j.put("note", note);
        if (pending) j.put("pend", true);
        return j;
    }

    /** Returns null when the entry has no valid day or time. */
    public static Encounter fromJson(JSONObject j) {
        int day = CycleLogic.parseIso(j.optString("d"));
        int min = parseTime(j.optString("t"));
        if (day == AppData.NONE || min < 0) return null;
        String pr = j.optString("prot", "");
        int prot = pr.equals("y") ? PROT_YES : pr.equals("n") ? PROT_NO : PROT_NONE;
        String note = j.has("note") ? j.optString("note") : null;
        Encounter en = new Encounter(day, min, prot, note); // stamped with this phone's zone...
        int tz = j.has("tz") ? j.optInt("tz", Integer.MIN_VALUE) : parseOffset(j.optString("at", null));
        if (tz != Integer.MIN_VALUE && Math.abs(tz) <= 18 * 60) en.tzMin = tz; // ...unless the data says otherwise
        String pu = j.optString("pull", ""), me = j.optString("med", "");
        en.pull = pu.equals("y") ? PULL_YES : pu.equals("n") ? PULL_NO : pu.equals("na") ? PULL_NA : PULL_NONE;
        en.med = me.equals("none") ? MED_NOTHING : me.equals("daily") ? MED_DAILY
                : me.equals("emergency") ? MED_EMERGENCY : me.equals("other") ? MED_OTHER : MED_NONE;
        en.medText = j.has("medtxt") ? j.optString("medtxt") : null;
        en.pending = j.optBoolean("pend", false);
        String id = j.optString("id", "");
        if (!id.isEmpty()) en.id = id;
        return en;
    }
}
