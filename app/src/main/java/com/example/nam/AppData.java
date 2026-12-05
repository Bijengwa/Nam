package com.example.nam;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeSet;

/** All tracker data. Saved as JSON (same backup format as the web version). */
public final class AppData {
    public static final int NONE = Integer.MIN_VALUE;

    public final TreeSet<Integer> days = new TreeSet<>();
    public final Map<Integer, DayLog> logs = new HashMap<>();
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

    public void clearAll() {
        days.clear();
        logs.clear();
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
                if (!l.symptoms.isEmpty()) j.put("sym", new JSONArray(l.symptoms));
                lo.put(CycleLogic.iso(e.getKey()), j);
            }
            o.put("logs", lo);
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
                JSONArray sy = j.optJSONArray("sym");
                if (sy != null) for (int i = 0; i < sy.length(); i++) l.symptoms.add(sy.optString(i));
                if (!l.isEmpty()) d.logs.put(day, l);
            }
        }
        int c = o.optInt("cyc", 28), p = o.optInt("per", 5);
        d.cyc = c >= 15 && c <= 60 ? c : 28;
        d.per = p >= 1 && p <= 14 ? p : 5;
        return d;
    }
}
