package com.example.nam;

import java.util.LinkedHashSet;
import java.util.Set;

/** What the person logged for one day. */
public final class DayLog {
    public String flow;   // Spotting, Light, Medium, Heavy
    public String mood;
    public String note;
    public final Set<String> symptoms = new LinkedHashSet<>();

    public boolean isEmpty() {
        return (flow == null || flow.isEmpty()) && (mood == null || mood.isEmpty())
                && (note == null || note.trim().isEmpty()) && symptoms.isEmpty();
    }
}
