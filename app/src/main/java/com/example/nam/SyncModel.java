package com.example.nam;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How tracker data is cut into small documents for sharing, and put back together. No Firebase here, so
 * it can be tested on its own.
 *
 * Paths inside a couple space:
 *   cycle/state        period days, the open period and the usual lengths
 *   days/{yyyy-MM-dd}  what was logged for one day (flow, mood, symptoms, habits, note)
 *   intimacy/{id}      one Intimacy entry
 */
public final class SyncModel {
    public static final String CYCLE = "cycle/state";
    public static final String DAYS = "days/";
    public static final String INTIM = "intimacy/";

    private SyncModel() {}

    /** Every document of this data, path -> JSON text. Sorted, so the same data gives the same result. */
    public static Map<String, String> pieces(AppData d) {
        Map<String, String> out = new TreeMap<>();
        try {
            JSONObject c = new JSONObject();
            JSONArray a = new JSONArray();
            for (int day : d.days) a.put(CycleLogic.iso(day));
            c.put("days", a);
            c.put("open", d.open == AppData.NONE ? JSONObject.NULL : CycleLogic.iso(d.open));
            c.put("cyc", d.cyc);
            c.put("per", d.per);
            out.put(CYCLE, c.toString());
            for (Map.Entry<Integer, DayLog> e : d.logs.entrySet()) {
                if (!e.getValue().isEmpty()) out.put(DAYS + CycleLogic.iso(e.getKey()), e.getValue().toJson().toString());
            }
            for (Encounter e : d.enc) out.put(INTIM + e.id, e.toJson().toString());
        } catch (JSONException ignored) {
            // plain values only: cannot happen
        }
        return out;
    }

    /** Put one document into the data. json == null means the document was deleted. Returns true if anything changed. */
    public static boolean apply(AppData d, String path, String json) {
        try {
            if (CYCLE.equals(path)) {
                if (json == null) return false; // the cycle document is never deleted on purpose
                JSONObject c = new JSONObject(json);
                JSONArray a = c.optJSONArray("days");
                java.util.TreeSet<Integer> days = new java.util.TreeSet<>();
                if (a != null) for (int i = 0; i < a.length(); i++) {
                    int x = CycleLogic.parseIso(a.optString(i));
                    if (x != AppData.NONE) days.add(x);
                }
                int open = c.isNull("open") ? AppData.NONE : CycleLogic.parseIso(c.optString("open"));
                int cyc = c.optInt("cyc", d.cyc), per = c.optInt("per", d.per);
                boolean same = days.equals(d.days) && open == d.open && cyc == d.cyc && per == d.per;
                d.days.clear();
                d.days.addAll(days);
                d.open = open;
                if (cyc >= 15 && cyc <= 60) d.cyc = cyc;
                if (per >= 1 && per <= 14) d.per = per;
                return !same;
            }
            if (path.startsWith(DAYS)) {
                int day = CycleLogic.parseIso(path.substring(DAYS.length()));
                if (day == AppData.NONE) return false;
                if (json == null) return d.logs.remove(day) != null;
                DayLog l = DayLog.fromJson(new JSONObject(json));
                DayLog old = d.logs.get(day);
                if (old != null && old.toJson().toString().equals(l.toJson().toString())) return false;
                if (l.isEmpty()) d.logs.remove(day);
                else d.logs.put(day, l);
                return true;
            }
            if (path.startsWith(INTIM)) {
                String id = path.substring(INTIM.length());
                int at = -1;
                for (int i = 0; i < d.enc.size(); i++) if (d.enc.get(i).id.equals(id)) at = i;
                if (json == null) {
                    if (at < 0) return false;
                    d.enc.remove(at);
                    return true;
                }
                Encounter e = Encounter.fromJson(new JSONObject(json));
                if (e == null) return false;
                e.id = id;
                if (at >= 0) {
                    if (d.enc.get(at).toJson().toString().equals(e.toJson().toString())) return false;
                    d.enc.set(at, e);
                } else {
                    d.enc.add(e);
                }
                d.sortEnc();
                return true;
            }
        } catch (JSONException ignored) {
            // a broken document is skipped
        }
        return false;
    }

    /**
     * First time two phones meet: keep everything from both. Period days are joined, day logs are joined
     * field by field (the shared copy wins where both have a value; notes are kept both), Intimacy entries
     * are joined by id and exact copies are dropped.
     */
    public static AppData merge(AppData shared, AppData mine) {
        AppData out;
        try {
            out = AppData.fromJson(shared.toJson());
        } catch (JSONException e) {
            out = new AppData();
        }
        boolean sharedEmpty = shared.days.isEmpty() && shared.logs.isEmpty() && shared.enc.isEmpty();
        out.days.addAll(mine.days);
        if (out.open == AppData.NONE) out.open = mine.open;
        if (sharedEmpty) { out.cyc = mine.cyc; out.per = mine.per; }
        for (Map.Entry<Integer, DayLog> e : mine.logs.entrySet()) {
            DayLog a = out.logs.get(e.getKey()), b = e.getValue();
            if (a == null) { out.logs.put(e.getKey(), copy(b)); continue; }
            if (a.flow == null) a.flow = b.flow;
            if (a.mood == null) a.mood = b.mood;
            if (a.sleep == null) a.sleep = b.sleep;
            if (a.alcohol == null) a.alcohol = b.alcohol;
            if (a.exercise == null) a.exercise = b.exercise;
            a.symptoms.addAll(b.symptoms);
            if (b.note != null && !b.note.trim().isEmpty()) {
                if (a.note == null || a.note.trim().isEmpty()) a.note = b.note;
                else if (!a.note.trim().equals(b.note.trim())) a.note = a.note.trim() + "\n" + b.note.trim();
            }
        }
        List<String> seen = new ArrayList<>();
        for (Encounter e : out.enc) seen.add(sameness(e));
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Encounter e : out.enc) ids.add(e.id);
        for (Encounter e : mine.enc) {
            if (ids.contains(e.id) || seen.contains(sameness(e))) continue;
            try {
                Encounter c = Encounter.fromJson(e.toJson());
                if (c != null) { out.enc.add(c); seen.add(sameness(c)); ids.add(c.id); }
            } catch (JSONException ignored) {
                // skip
            }
        }
        out.sortEnc();
        return out;
    }

    /** Everything but the id: two entries with the same text are the same entry typed twice. */
    private static String sameness(Encounter e) {
        try {
            JSONObject j = e.toJson();
            j.remove("id");
            return j.toString();
        } catch (JSONException x) {
            return e.id;
        }
    }

    private static DayLog copy(DayLog l) {
        try {
            return DayLog.fromJson(l.toJson());
        } catch (JSONException e) {
            return new DayLog();
        }
    }

    /** Short fingerprint of a document, to know what was already sent. */
    static String mark(String json) {
        return json.length() + ":" + Integer.toHexString(json.hashCode());
    }

    /** What to send so the shared copy matches the data: path -> JSON (null = delete). */
    public static Map<String, String> diff(Map<String, String> now, Map<String, String> sentMarks) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : now.entrySet()) {
            if (!mark(e.getValue()).equals(sentMarks.get(e.getKey()))) out.put(e.getKey(), e.getValue());
        }
        for (Iterator<String> it = sentMarks.keySet().iterator(); it.hasNext(); ) {
            String k = it.next();
            if (!now.containsKey(k)) out.put(k, null);
        }
        return out;
    }
}
