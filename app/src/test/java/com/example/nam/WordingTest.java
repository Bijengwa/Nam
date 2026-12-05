package com.example.nam;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WordingTest {
    @Test
    public void herPhoneSpeaksInFirstPerson() {
        assertEquals("My cycle", MainActivity.firstPerson("Her cycle"));
        assertEquals("Log how I feel", MainActivity.firstPerson("Log how she feels"));
        assertEquals("Did I take anything?", MainActivity.firstPerson("Did she take anything?"));
        assertEquals("Predictions are simple averages from my own history.", MainActivity.firstPerson("Predictions are simple averages from her own history."));
        assertEquals("Press \"My period started\" when it begins.", MainActivity.firstPerson("Press \"Her period started\" when it begins."));
        assertEquals("Other words stay", MainActivity.firstPerson("Other words stay"));
    }
}
