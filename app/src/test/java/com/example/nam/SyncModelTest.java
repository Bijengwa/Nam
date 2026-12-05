package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.HashMap;
import java.util.Map;

@RunWith(RobolectricTestRunner.class) // org.json comes from Android
public class SyncModelTest {
    private static AppData sample() {
        AppData d = new AppData();
        for (int i = 0; i < 5; i++) d.days.add(CycleLogic.dayOf(2026, 10, 23 + i));
        d.logFor(CycleLogic.dayOf(2026, 10, 24)).mood = "Calm";
        d.enc.add(new Encounter(CycleLogic.dayOf(2026, 11, 1), 22 * 60, Encounter.PROT_YES, "a"));
        return d;
    }

    @Test
    public void piecesRebuildTheSameData() {
        AppData d = sample();
        Map<String, String> p = SyncModel.pieces(d);
        assertEquals(3, p.size());
        AppData back = new AppData();
        for (Map.Entry<String, String> e : p.entrySet()) SyncModel.apply(back, e.getKey(), e.getValue());
        assertEquals(d.toJson(), back.toJson());
    }

    @Test
    public void applyingTheSameDocumentTwiceChangesNothing() {
        AppData d = sample();
        Map<String, String> p = SyncModel.pieces(d);
        for (Map.Entry<String, String> e : p.entrySet()) assertFalse(e.getKey(), SyncModel.apply(d, e.getKey(), e.getValue()));
    }

    @Test
    public void deletedDocumentsAreRemoved() {
        AppData d = sample();
        String id = d.enc.get(0).id;
        assertTrue(SyncModel.apply(d, SyncModel.INTIM + id, null));
        assertTrue(d.enc.isEmpty());
        assertTrue(SyncModel.apply(d, SyncModel.DAYS + "2026-11-24", null));
        assertTrue(d.logs.isEmpty());
    }

    @Test
    public void diffSendsOnlyChangesAndDeletes() {
        AppData d = sample();
        Map<String, String> sent = new HashMap<>();
        for (Map.Entry<String, String> e : SyncModel.pieces(d).entrySet()) sent.put(e.getKey(), SyncModel.mark(e.getValue()));
        assertTrue(SyncModel.diff(SyncModel.pieces(d), sent).isEmpty());
        d.enc.clear();
        d.days.add(CycleLogic.dayOf(2026, 11, 23));
        Map<String, String> todo = SyncModel.diff(SyncModel.pieces(d), sent);
        assertEquals(2, todo.size());
        assertTrue(todo.containsKey(SyncModel.CYCLE));
        String intimPath = null;
        for (String k : todo.keySet()) if (k.startsWith(SyncModel.INTIM)) intimPath = k;
        assertNull(todo.get(intimPath));
    }

    @Test
    public void firstMergeKeepsBothPhonesData() {
        AppData his = sample();                // his phone: her 2026 history, his entries
        AppData hers = new AppData();          // her phone: a later period and her own day log
        for (int i = 0; i < 4; i++) hers.days.add(CycleLogic.dayOf(2026, 11, 23 + i));
        hers.logFor(CycleLogic.dayOf(2026, 10, 24)).symptoms.add("Tired");
        hers.logFor(CycleLogic.dayOf(2026, 10, 24)).mood = "Happy";
        AppData m = SyncModel.merge(hers, his);
        assertEquals(9, m.days.size());
        DayLog l = m.logs.get(CycleLogic.dayOf(2026, 10, 24));
        assertEquals("Happy", l.mood);          // the shared copy wins where both have a value
        assertTrue(l.symptoms.contains("Tired"));
        assertEquals(1, m.enc.size());
        // merging again does not duplicate anything
        AppData again = SyncModel.merge(m, his);
        assertEquals(m.toJson(), again.toJson());
    }

    @Test
    public void entryIdSurvivesBackups() throws Exception {
        AppData d = sample();
        String id = d.enc.get(0).id;
        assertEquals(id, AppData.fromJson(d.toJson()).enc.get(0).id);
    }
}
