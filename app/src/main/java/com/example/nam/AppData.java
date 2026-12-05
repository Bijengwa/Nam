package com.example.nam;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** All tracker data. Saved as JSON (same backup format as the web version). */
public final class AppData {
    public static final int NONE = Integer.MIN_VALUE;

    public final TreeSet<Integer> days = new TreeSet<>();
    public final Map<Integer, DayLog> logs = new HashMap<>();
    /** The private "Intimacy" log, oldest first. */
    public final List<Encounter> enc = new ArrayList<>();
    public int open = NONE;
    public int cyc = 28;
    public int per = 5;

    public DayLog logFor(int day) {
        DayLog l = logs.get(day);
        if (l == null) { l = new DayLog(); logs.put(day, l); }
        return l;
    }

    public void cleanLog(int day) {
        DayLog l = logs.get(day);
        if (l != null && l.isEmpty()) logs.remove(day);
    }

    public void sortEnc() {
        Collections.sort(enc, (a, b) -> Long.compare(a.key(), b.key()));
    }

    /** Entries for one day, oldest first. */
    public List<Encounter> encOn(int day) {
        List<Encounter> out = new ArrayList<>();
        for (Encounter e : enc) if (e.day == day) out.add(e);
        return out;
    }

    /** All entries, newest first. */
    public List<Encounter> encNewestFirst() {
        List<Encounter> out = new ArrayList<>(enc);
        Collections.sort(out, (a, b) -> Long.compare(b.key(), a.key()));
        return out;
    }

    public java.util.Set<Integer> encDays() {
        java.util.Set<Integer> out = new java.util.HashSet<>();
        for (Encounter e : enc) out.add(e.day);
        return out;
    }

    public void clearAll() {
        days.clear();
        logs.clear();
        enc.clear();
        open = NONE;
    }

    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            JSONArray a = new JSONArray();
            for (int d : days) a.put(CycleLogic.iso(d));
            o.put("days", a);
            o.put("open", open == NONE ? JSONObject.NULL : CycleLogic.iso(open));
            JSONObject lo = new JSONObject();
            for (Map.Entry<Integer, DayLog> e : logs.entrySet()) {
                DayLog l = e.getValue();
                if (l.isEmpty()) continue;
                JSONObject j = new JSONObject();
                if (l.flow != null) j.put("flow", l.flow);
                if (l.mood != null) j.put("mood", l.mood);
                if (l.note != null && !l.note.trim().isEmpty()) j.put("note", l.note);
                if (l.sleep != null) j.put("sleep", l.sleep);
                if (l.alcohol != null) j.put("alcohol", l.alcohol);
                if (l.exercise != null) j.put("exercise", l.exercise);
                if (!l.symptoms.isEmpty()) j.put("sym", new JSONArray(l.symptoms));
                lo.put(CycleLogic.iso(e.getKey()), j);
            }
            o.put("logs", lo);
            JSONArray ia = new JSONArray();
            for (Encounter e : encNewestFirst()) {
                JSONObject j = new JSONObject();
                j.put("d", CycleLogic.iso(e.day));
                j.put("t", Encounter.saveTime(e.minute));
                j.put("tz", e.tzMin);                    // offset in minutes of the zone the time was typed in
                j.put("at", e.isoWithOffset());          // the same moment as ISO 8601 with offset
                j.put("ms", e.epochMillis());            // and as milliseconds since 1970 (UTC)
                if (e.prot != Encounter.PROT_NONE) j.put("prot", e.prot == Encounter.PROT_YES ? "y" : "n");
                if (e.pull != Encounter.PULL_NONE) j.put("pull", e.pull == Encounter.PULL_YES ? "y" : e.pull == Encounter.PULL_NO ? "n" : "na");
                if (e.med != Encounter.MED_NONE) {
                    j.put("med", e.med == Encounter.MED_NOTHING ? "none" : e.med == Encounter.MED_DAILY ? "daily"
                            : e.med == Encounter.MED_EMERGENCY ? "emergency" : "other");
                    if (e.med == Encounter.MED_OTHER && e.medText != null && !e.medText.trim().isEmpty()) j.put("medtxt", e.medText.trim());
                }
                if (e.hasNote()) j.put("note", e.note);
                ia.put(j);
            }
            if (ia.length() > 0) o.put("intim", ia);
            o.put("cyc", cyc);
            o.put("per", per);
            return o.toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    /** Throws if the text is not tracker data. */
    public static AppData fromJson(String s) throws JSONException {
        JSONObject o = new JSONObject(s);
        if (!o.has("days")) throw new JSONException("no days");
        AppData d = new AppData();
        JSONArray a = o.getJSONArray("days");
        for (int i = 0; i < a.length(); i++) {
            int x = CycleLogic.parseIso(a.optString(i));
            if (x != NONE) d.days.add(x);
        }
        d.open = o.isNull("open") ? NONE : CycleLogic.parseIso(o.optString("open"));
        JSONObject lo = o.optJSONObject("logs");
        if (lo != null) {
            Iterator<String> it = lo.keys();
            while (it.hasNext()) {
                String k = it.next();
                int day = CycleLogic.parseIso(k);
                JSONObject j = lo.optJSONObject(k);
                if (day == NONE || j == null) continue;
                DayLog l = new DayLog();
                l.flow = j.has("flow") ? j.optString("flow") : null;
                l.mood = j.has("mood") ? j.optString("mood") : null;
                l.note = j.has("note") ? j.optString("note") : null;
                l.sleep = j.has("sleep") ? j.optString("sleep") : null;
                l.alcohol = j.has("alcohol") ? j.optString("alcohol") : null;
                l.exercise = j.has("exercise") ? j.optString("exercise") : null;
                JSONArray sy = j.optJSONArray("sym");
                if (sy != null) for (int i = 0; i < sy.length(); i++) l.symptoms.add(sy.optString(i));
                if (!l.isEmpty()) d.logs.put(day, l);
            }
        }
        // "intim" is missing in data saved before the Intimacy log existed: that is fine.
        JSONArray ia = o.optJSONArray("intim");
        if (ia != null) {
            for (int i = 0; i < ia.length(); i++) {
                JSONObject j = ia.optJSONObject(i);
                if (j == null) continue;
                int day = CycleLogic.parseIso(j.optString("d"));
                int min = Encounter.parseTime(j.optString("t"));
                if (day == NONE || min < 0) continue;
                String pr = j.optString("prot", "");
                int prot = pr.equals("y") ? Encounter.PROT_YES : pr.equals("n") ? Encounter.PROT_NO : Encounter.PROT_NONE;
                String note = j.has("note") ? j.optString("note") : null;
                Encounter en = new Encounter(day, min, prot, note); // stamped with this phone's zone...
                int tz = j.has("tz") ? j.optInt("tz", Integer.MIN_VALUE) : Encounter.parseOffset(j.optString("at", null));
                if (tz != Integer.MIN_VALUE && Math.abs(tz) <= 18 * 60) en.tzMin = tz; // ...unless the data says otherwise
                String pu = j.optString("pull", ""), me = j.optString("med", "");
                en.pull = pu.equals("y") ? Encounter.PULL_YES : pu.equals("n") ? Encounter.PULL_NO : pu.equals("na") ? Encounter.PULL_NA : Encounter.PULL_NONE;
                en.med = me.equals("none") ? Encounter.MED_NOTHING : me.equals("daily") ? Encounter.MED_DAILY
                        : me.equals("emergency") ? Encounter.MED_EMERGENCY : me.equals("other") ? Encounter.MED_OTHER : Encounter.MED_NONE;
                en.medText = j.has("medtxt") ? j.optString("medtxt") : null;
                d.enc.add(en);
            }
            d.sortEnc();
        }
        int c = o.optInt("cyc", 28), p = o.optInt("per", 5);
        d.cyc = c >= 15 && c <= 60 ? c : 28;
        d.per = p >= 1 && p <= 14 ? p : 5;
        return d;
    }
}
