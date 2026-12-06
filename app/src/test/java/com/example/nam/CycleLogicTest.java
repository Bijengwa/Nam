package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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

    // ---------- day-by-day risk ----------
    private static void expect(CycleLogic.Result r, CycleLogic.Kind k, int from, int to) {
        for (int x = from; x <= to; x++) assertEquals("day S+" + (x - S), k, r.kindOf(S + x));
    }

    @Test
    public void currentCycleHasEveryBandInOrder() {
        // periods S, S+28, S+56 (4 days); today S+60. Cycles 28, 28 -> too few, so 4 days of give: 24..32.
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        expect(r, CycleLogic.Kind.PERIOD, 56, 59);
        expect(r, CycleLogic.Kind.SAFE, 60, 60);
        expect(r, CycleLogic.Kind.CAUTION, 61, 64);
        expect(r, CycleLogic.Kind.DANGER, 65, 69);
        expect(r, CycleLogic.Kind.OVULATION, 70, 70);   // 14 days before the next period (S+84)
        expect(r, CycleLogic.Kind.DANGER, 71, 71);
        expect(r, CycleLogic.Kind.CAUTION, 72, 76);
        expect(r, CycleLogic.Kind.SAFE, 77, 83);
        expect(r, CycleLogic.Kind.EXPECTED, 84, 87);
        expect(r, CycleLogic.Kind.SAFE, 88, 88);
    }

    @Test
    public void predictionsRollOnForeverAndRepeat() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        for (int x = 84; x < 84 + 28; x++) {
            for (int k = 1; k <= 20; k++) {
                assertEquals("day S+" + x + " + " + k + " cycles", r.kindOf(S + x), r.kindOf(S + x + 28 * k));
            }
        }
        assertTrue(r.kindOf(S + 60 + 500) != CycleLogic.Kind.NONE);
        assertTrue(r.kindOf(S + 60 + 5000) != CycleLogic.Kind.NONE);
    }

    @Test
    public void pastCyclesUseTheRealNextStart() {
        // cycles of 35, 28, 28 days: the first one ovulated 14 days before S+35
        AppData d = new AppData();
        int[] starts = {0, 35, 63, 91};
        for (int st : starts) for (int i = 0; i < 4; i++) d.days.add(S + st + i);
        CycleLogic.Result r = CycleLogic.calc(d, S + 100);
        assertEquals(CycleLogic.Kind.OVULATION, r.kindOf(S + 21));
        expect(r, CycleLogic.Kind.DANGER, 16, 20);
        expect(r, CycleLogic.Kind.DANGER, 22, 22);
        assertEquals(CycleLogic.Kind.SAFE, r.kindOf(S + 4)); // the day after the period, well before the band
        // second cycle (28 days): ovulation S+49
        assertEquals(CycleLogic.Kind.OVULATION, r.kindOf(S + 49));
    }

    @Test
    public void cautionCoversHowMuchHerCyclesVary() {
        // cycles 30, 28, 33, 29: shortest 28, longest 33 -> rhythm band is cycle day 10 to 22 (offsets 9..21)
        AppData d = new AppData();
        int[] starts = {0, 30, 58, 91, 120};
        for (int st : starts) for (int i = 0; i < 4; i++) d.days.add(S + st + i);
        CycleLogic.Result r = CycleLogic.calc(d, S + 125);
        assertEquals(28, r.shortest);
        assertEquals(33, r.longest);
        int a = S + 120;
        assertEquals(CycleLogic.Kind.SAFE, r.kindOf(a + 4));
        assertEquals(CycleLogic.Kind.SAFE, r.kindOf(a + 7));
        assertEquals(CycleLogic.Kind.CAUTION, r.kindOf(a + 8));   // 2 days before the danger window (estimate 29: starts a+10)
        assertEquals(CycleLogic.Kind.CAUTION, r.kindOf(a + 9));
        assertEquals(CycleLogic.Kind.CAUTION, r.kindOf(a + 21));
    }

    @Test
    public void anObviousOutlierCycleIsLeftOut() {
        AppData d = new AppData();
        int[] starts = {0, 28, 56, 84, 112, 172}; // the last cycle is 60 days
        for (int st : starts) for (int i = 0; i < 4; i++) d.days.add(S + st + i);
        CycleLogic.Result r = CycleLogic.calc(d, S + 175);
        assertEquals(4, r.cyclesUsed);
        assertEquals(28, r.longest);
    }

    @Test
    public void aLatePeriodMakesCautionDaysAndIsExpectedFromToday() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 90); // due on S+84, not started
        assertTrue(r.overdue);
        expect(r, CycleLogic.Kind.CAUTION, 84, 89);
        expect(r, CycleLogic.Kind.EXPECTED, 90, 93);
        assertEquals(S + 90, r.upcomingStart(1));
        assertEquals(S + 118, r.upcomingStart(2));
    }

    @Test
    public void loggingANewPeriodMovesEveryPrediction() {
        AppData d = regular();
        CycleLogic.Result before = CycleLogic.calc(d, S + 80);
        assertEquals(CycleLogic.Kind.EXPECTED, before.kindOf(S + 112));
        CycleLogic.addPeriod(d, S + 90, S + 93, S + 95); // came 6 days late
        CycleLogic.Result after = CycleLogic.calc(d, S + 95);
        assertEquals(30, after.avgCycle);                       // the plain average is still shown
        assertEquals(S + 118, after.next);                      // but the estimate is the earlier 28 (median of 28, 28, 34)
        assertEquals(S + 120, after.nextLate);
        assertEquals(CycleLogic.Kind.EXPECTED, after.kindOf(S + 118));
        assertEquals(CycleLogic.Kind.EXPECTED, after.kindOf(S + 120));
        assertTrue(after.kindOf(S + 112) != CycleLogic.Kind.EXPECTED);
    }

    @Test
    public void aPeriodStillOnIsExpectedToLastItsUsualDays() {
        AppData d = regular();
        CycleLogic.startOrEnd(d, S + 85, S + 85); // started on S+85, still on
        CycleLogic.Result r = CycleLogic.calc(d, S + 85);
        expect(r, CycleLogic.Kind.PERIOD, 85, 85);
        expect(r, CycleLogic.Kind.EXPECTED, 86, 88);
        assertTrue(r.kindOf(S + 89) != CycleLogic.Kind.EXPECTED);
    }

    @Test
    public void nothingIsKnownBeforeTheFirstPeriodOrWithoutData() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        assertEquals(CycleLogic.Kind.NONE, r.kindOf(S - 200));
        assertEquals(CycleLogic.Kind.NONE, CycleLogic.calc(new AppData(), S).kindOf(S));
    }

    @Test
    public void runsAndNextRuns() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        int[] run = r.runAt(S + 66);
        assertEquals(S + 65, run[0]);
        assertEquals(S + 71, run[1]);
        int[] next = r.nextRun(S + 60, CycleLogic.Level.DANGER);
        assertEquals(S + 65, next[0]);
        assertEquals(S + 71, next[1]);
        int[] after = r.nextRun(S + 68, CycleLogic.Level.DANGER); // inside one: gives the one after it
        assertEquals(S + 93, after[0]);
        assertEquals(S + 99, after[1]);
        assertEquals(CycleLogic.Level.DANGER, CycleLogic.level(CycleLogic.Kind.OVULATION));
        assertEquals(CycleLogic.Level.PERIOD, CycleLogic.level(CycleLogic.Kind.EXPECTED));
    }

    @Test
    public void rangesReadNicely() {
        assertEquals("7 Jan", CycleLogic.niceRange(CycleLogic.dayOf(2027, 0, 7), CycleLogic.dayOf(2027, 0, 7)));
        assertEquals("7\u201313 Jan", CycleLogic.niceRange(CycleLogic.dayOf(2027, 0, 7), CycleLogic.dayOf(2027, 0, 13)));
        assertEquals("28 Dec \u2013 3 Jan", CycleLogic.niceRange(CycleLogic.dayOf(2026, 11, 28), CycleLogic.dayOf(2027, 0, 3)));
    }

    @Test
    public void everyPhaseCountsItsOwnDays() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        CycleLogic.Phase p = r.phaseOf(S + 58);                 // period S+56..S+59
        assertEquals(CycleLogic.Level.PERIOD, p.level);
        assertEquals(3, p.n);
        assertEquals(1, p.left());
        assertEquals("Day 3 of period (1 left)", p.text());
        p = r.phaseOf(S + 60);                                  // one safe day
        assertEquals("Day 1 of safe days (last day)", p.text());
        p = r.phaseOf(S + 62);                                  // caution S+61..S+64
        assertEquals("Day 2 of caution (2 left)", p.text());
        p = r.phaseOf(S + 66);                                  // danger S+65..S+71 (ovulation counts as danger)
        assertEquals("Day 2 of danger days (5 left)", p.text());
        assertEquals("Day 6 of danger days (1 left)", r.phaseOf(S + 70).text());
        assertEquals("Day 1 of safe days (6 left)", r.phaseOf(S + 77).text());
        assertEquals("Day 1 of period (3 left)", r.phaseOf(S + 84).text());   // expected period
        assertNull(r.phaseOf(S - 300));
    }

    @Test
    public void aPeriodStillOnCountsOnToTheDaysItUsuallyLasts() {
        AppData d = regular();
        CycleLogic.startOrEnd(d, S + 85, S + 87);               // started S+85, today S+87 = day 3
        CycleLogic.Result r = CycleLogic.calc(d, S + 87);
        CycleLogic.Phase p = r.phaseOf(S + 87);
        assertEquals(3, p.n);
        assertEquals(4, p.total);
    }

    // ---------- predicting the next period from recent cycles ----------
    /** Cycles 29, 31, 35, 32, 30, 28 (made-up numbers): median of 6 = 30.5, average of last 3 = 30, average of 6 = 30.8. */
    private static AppData recentlyShortening() {
        AppData d = new AppData();
        int[] gaps = {0, 29, 31, 35, 32, 30, 28};
        int at = 0;
        for (int g : gaps) {
            at += g;
            for (int i = 0; i < 4; i++) d.days.add(S + at + i);
        }
        return d;
    }

    private static int lastStart(AppData d) { return CycleLogic.calc(d, S + 1000).last.start; }

    @Test
    public void nextPeriodIsTheEarlierOfMedianOfSixAndAverageOfLastThree() {
        AppData d = recentlyShortening();
        int ls = S + 185;                                       // 29+31+35+32+30+28 = 185
        CycleLogic.Result r = CycleLogic.calc(d, ls + 5);
        assertEquals(ls, r.last.start);
        assertEquals(31, r.avgCycle);                           // plain average of 6 (30.8)
        assertEquals(30, r.cycleEst);                           // earliest of 30.5 and 30
        assertEquals(31, r.cycleLate);                          // latest of 30.5, 30, 30.8 (rounded)
        assertEquals(ls + 30, r.next);
        assertEquals(ls + 31, r.nextLate);
    }

    @Test
    public void steadyCyclesGiveOnePlainDate() {
        CycleLogic.Result r = CycleLogic.calc(regular(), S + 60);
        assertEquals(28, r.cycleEst);
        assertEquals(28, r.cycleLate);
        assertEquals(r.next, r.nextLate);
    }

    @Test
    public void dangerCoversOvulationForTheEarliestAndLatestStart() {
        CycleLogic.Result r = CycleLogic.calc(recentlyShortening(), S + 190);
        int oe = r.next - 14, ol = r.nextLate - 14;             // two days that ovulation may fall on
        assertEquals(CycleLogic.Kind.OVULATION, r.kindOf(oe));
        assertEquals(CycleLogic.Kind.OVULATION, r.kindOf(ol));
        assertEquals(CycleLogic.Kind.DANGER, r.kindOf(oe - 5));
        assertEquals(CycleLogic.Kind.DANGER, r.kindOf(ol + 1));
        assertEquals(CycleLogic.Kind.CAUTION, r.kindOf(oe - 6));
        assertEquals(CycleLogic.Kind.CAUTION, r.kindOf(ol + 2));
    }

    @Test
    public void theExpectedPeriodIsARangeAndNotLateInsideIt() {
        AppData d = recentlyShortening();
        CycleLogic.Result r = CycleLogic.calc(d, S + 185 + 30);   // the earliest day it may start, not started
        assertTrue(!r.overdue);
        assertEquals(0, r.late);
        assertEquals(CycleLogic.Kind.EXPECTED, r.kindOf(r.next));
        assertEquals(CycleLogic.Kind.EXPECTED, r.kindOf(r.nextLate + 3));         // 4 days of period after the latest start
        assertTrue(r.kindOf(r.nextLate + 4) != CycleLogic.Kind.EXPECTED);
        CycleLogic.Result inside = CycleLogic.calc(d, r.nextLate);
        assertTrue(!inside.overdue);
        CycleLogic.Result after = CycleLogic.calc(d, r.nextLate + 1);
        assertTrue(after.overdue);                                // past even the latest start
        assertEquals(after.today - after.next, after.late);
    }
}
