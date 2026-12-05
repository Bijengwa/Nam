package com.example.nam;

import java.util.LinkedHashSet;
import java.util.Set;

/** What the person logged for one day. */
public final class DayLog {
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
}
