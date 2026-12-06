package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Checks the cycle maths: fertile window, dates and the exact moment of an entry. */
public class CycleLogicTest {
    private static final int S = CycleLogic.dayOf(2026, 0, 1); // 1 Jan 2026

    /** Periods of 4 days starting on day S, S+28 and S+56. */
    private static AppData regular() {
        AppData d = new AppData();
        for (int k = 0; k < 3; k++) for (int i = 0; i < 4; i++) d.days.add(S + 28 * k + i);
        return d;
    }

    @Test
    public void dayNumbersRoundTrip() {
        assertEquals("2026-01-01", CycleLogic.iso(S));
        assertEquals(S, CycleLogic.parseIso("2026-01-01"));
        assertEquals(S + 31, CycleLogic.parseIso("2026-02-01"));
        assertEquals(Integer.MIN_VALUE, CycleLogic.parseIso("nonsense"));
    }

    @Test
    public void averageCycleIs28() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        assertEquals(28, r.avgCycle);
        assertEquals(S + 84, r.next);
    }

    @Test
    public void windowIsFiveDaysBeforeToOneDayAfterOvulation() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        // Next period S+84, ovulation 14 days before = S+70, window S+65 .. S+71.
        assertFalse(CycleLogic.inFertileWindow(r, S + 64));
        for (int x = 65; x <= 71; x++) assertTrue("day " + x, CycleLogic.inFertileWindow(r, S + x));
        assertFalse(CycleLogic.inFertileWindow(r, S + 72));
    }

    @Test
    public void pastCyclesUseTheRealNextPeriod() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        // First cycle ended with the period on S+28: ovulation S+14, window S+9 .. S+15.
        assertFalse(CycleLogic.inFertileWindow(r, S + 8));
        assertTrue(CycleLogic.inFertileWindow(r, S + 9));
        assertTrue(CycleLogic.inFertileWindow(r, S + 15));
        assertFalse(CycleLogic.inFertileWindow(r, S + 16));
    }

    @Test
    public void periodDaysAreNeverFertile() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        for (int x : r.all) assertFalse(CycleLogic.inFertileWindow(r, x));
    }

    @Test
    public void noDataMeansNoWindow() {
        CycleLogic.Result r = CycleLogic.calc(new AppData(), S);
        assertFalse(CycleLogic.inFertileWindow(r, S));
    }

    @Test
    public void futureWindowAgreesWithResultFertile() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        for (int x : r.fertile) assertTrue("day " + (x - S), CycleLogic.inFertileWindow(r, x));
    }

    @Test
    public void entryMomentIsUnambiguous() {
        Encounter e = new Encounter(S, 21 * 60 + 30, Encounter.PROT_NONE, null);
        e.tzMin = 180; // UTC+03:00
        assertEquals("2026-01-01T21:30:00+03:00", e.isoWithOffset());
        assertEquals(S * 86_400_000L + (18 * 60 + 30) * 60_000L, e.epochMillis()); // 18:30 UTC
        e.tzMin = -330; // UTC-05:30
        assertEquals("2026-01-01T21:30:00-05:30", e.isoWithOffset());
        assertEquals(-330, Encounter.parseOffset(e.isoWithOffset()));
        assertEquals(0, Encounter.parseOffset("2026-01-01T21:30:00Z"));
        assertEquals(Integer.MIN_VALUE, Encounter.parseOffset("2026-01-01T21:30:00"));
    }

    @Test
    public void timeParsing() {
        assertEquals(21 * 60 + 5, Encounter.parseTime("21:05"));
        assertEquals(-1, Encounter.parseTime("24:00"));
        assertEquals(-1, Encounter.parseTime("9pm"));
        assertEquals("09:05", Encounter.saveTime(9 * 60 + 5));
    }

    @Test
    public void addPastPeriodFillsEveryDayOnce() {
        AppData d = new AppData();
        assertEquals(null, CycleLogic.addPeriod(d, S, S + 4, S + 100));
        assertEquals(null, CycleLogic.addPeriod(d, S + 2, S + 6, S + 100)); // overlap: no duplicates
        assertEquals(7, d.days.size());
        CycleLogic.Result r = CycleLogic.calc(d, S + 100);
        assertEquals(1, r.periods.size());
        assertEquals(7, r.periods.get(0).len);
    }

    @Test
    public void addPastPeriodRefusesBadRanges() {
        AppData d = new AppData();
        assertTrue(CycleLogic.addPeriod(d, S + 5, S + 2, S + 100) != null);   // end before start
        assertTrue(CycleLogic.addPeriod(d, S, S + 200, S + 100) != null);     // future
        assertTrue(CycleLogic.addPeriod(d, S, S + 30, S + 100) != null);      // absurdly long
        assertTrue(d.days.isEmpty());
    }

    @Test
    public void wrongPeriodCanBeDeletedAndOneDayRemoved() {
        AppData d = new AppData();
        CycleLogic.addPeriod(d, S, S + 4, S + 100);
        CycleLogic.addPeriod(d, S + 28, S + 32, S + 100);
        CycleLogic.toggleDay(d, S + 2, S + 100); // remove one day
        assertFalse(d.days.contains(S + 2));
        assertEquals(9, d.days.size());
        CycleLogic.Result r = CycleLogic.calc(d, S + 100);
        CycleLogic.deletePeriod(d, r.periods.get(r.periods.size() - 1));
        assertEquals(4, d.days.size());
    }
}
