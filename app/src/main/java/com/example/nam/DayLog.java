package com.example.nam;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.Set;

/** What the person logged for one day. */
public final class DayLog {
    /** The choices offered on the day sheet (also what an import accepts). */
    public static final String[] FLOW = {"Spotting", "Light", "Medium", "Heavy"};
    public static final String[] SYM = {"Cramps", "Headache", "Back pain", "Bloating", "Tender breasts", "Acne", "Tired", "Nausea", "Cravings", "Trouble sleeping"};
    public static final String[] SLEEP = {"Under 5 h", "5\u20136 h", "7\u20138 h", "9+ h"};
    public static final String[] ALCOHOL = {"None", "1\u20132 drinks", "3+ drinks"};
    public static final String[] EXERCISE = {"None", "Light", "Moderate", "Intense"};
    public static final String[] MOOD = {"Happy", "Calm", "Sad", "Angry", "Anxious", "Moody"};

    public String flow;   // Spotting, Light, Medium, Heavy
    public String mood;
    public String note;
    public String sleep;     // Under 5 h, 5–6 h, 7–8 h, 9+ h
    public String alcohol;   // None, 1–2 drinks, 3+ drinks
    public String exercise;  // None, Light, Moderate, Intense
    public final Set<String> symptoms = new LinkedHashSet<>();

    public boolean isEmpty() {
        return (flow == null || flow.isEmpty()) && (mood == null || mood.isEmpty())
                && (note == null || note.trim().isEmpty()) && symptoms.isEmpty()
                && (sleep == null || sleep.isEmpty()) && (alcohol == null || alcohol.isEmpty())
                && (exercise == null || exercise.isEmpty());
    }

    public JSONObject toJson() throws JSONException {
        JSONObject j = new JSONObject();
        if (flow != null) j.put("flow", flow);
        if (mood != null) j.put("mood", mood);
        if (note != null && !note.trim().isEmpty()) j.put("note", note);
        if (sleep != null) j.put("sleep", sleep);
        if (alcohol != null) j.put("alcohol", alcohol);
        if (exercise != null) j.put("exercise", exercise);
        if (!symptoms.isEmpty()) j.put("sym", new JSONArray(symptoms));
        return j;
    }

    public static DayLog fromJson(JSONObject j) {
        DayLog l = new DayLog();
        l.flow = j.has("flow") ? j.optString("flow") : null;
        l.mood = j.has("mood") ? j.optString("mood") : null;
        l.note = j.has("note") ? j.optString("note") : null;
        l.sleep = j.has("sleep") ? j.optString("sleep") : null;
        l.alcohol = j.has("alcohol") ? j.optString("alcohol") : null;
        l.exercise = j.has("exercise") ? j.optString("exercise") : null;
        JSONArray sy = j.optJSONArray("sym");
        if (sy != null) for (int i = 0; i < sy.length(); i++) l.symptoms.add(sy.optString(i));
        return l;
    }
}
