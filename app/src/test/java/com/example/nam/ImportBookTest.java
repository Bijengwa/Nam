package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;

/** Reading .xlsx files (fake dates only) and CSV through ImportBook. */
@RunWith(RobolectricTestRunner.class)
public class ImportBookTest {
    private static final int TODAY = CycleLogic.dayOf(2026, 11, 5);
    private static final String[] HEAD = {"start", "end", "length_days", "cycle_length_days", "still_on"};

    private static int d(int m0, int day) { return CycleLogic.dayOf(2026, m0, day); }

    private static byte[] sample(boolean inline) throws IOException {
        XlsxFixture f = new XlsxFixture();
        f.inline = inline;
        f.sheet("How to", new Object[]{"Fill in the Periods sheet", "then import it"});
        f.sheet("Periods", HEAD,
                new Object[]{(double) XlsxFixture.serial(d(0, 5)), (double) XlsxFixture.serial(d(0, 9)), 5, 28, "no"},       // Excel dates
                new Object[]{"2026-02-02", "2026-02-06", 5, null, "no"},                                                      // text dates, gap in columns
                new Object[]{(double) XlsxFixture.serial(d(2, 4)), null, 4, null, "no"},                                       // no end: uses length_days
                new Object[]{"nonsense", "x"});                                                                                 // bad row
        f.sheet("Calendar", new Object[]{"date", "kind"}, new Object[]{"2026-01-01", "Safe"});
        return f.build();
    }

    @Test
    public void readsPeriodsFromExcelDatesAndTextDates() throws Exception {
        for (boolean inline : new boolean[]{false, true}) {
            ImportBook b = ImportBook.read(sample(inline), TODAY, 5);
            assertTrue(b.xlsx);
            assertEquals(3, b.periods.periods.size());
            assertEquals(d(0, 5), b.periods.periods.get(0)[0]);
            assertEquals(d(0, 9), b.periods.periods.get(0)[1]);
            assertEquals(d(1, 2), b.periods.periods.get(1)[0]);
            assertEquals(d(1, 6), b.periods.periods.get(1)[1]);
            assertEquals(d(2, 7), b.periods.periods.get(2)[1]);           // 4 days from 4 March
            assertEquals(1, b.periods.badLines.size());
            assertEquals(14, b.periods.days());
        }
    }

    @Test
    public void otherSheetsAreIgnoredAndSheetNameIgnoresCase() throws Exception {
        byte[] x = new XlsxFixture()
                .sheet("Calendar", new Object[]{"start", "end"}, new Object[]{"2026-01-01", "2026-01-03"})
                .sheet(" periods ", HEAD, new Object[]{"2026-03-01", "2026-03-04"})
                .build();
        ImportBook b = ImportBook.read(x, TODAY, 5);
        assertEquals(1, b.periods.periods.size());
        assertEquals(d(2, 1), b.periods.periods.get(0)[0]);
    }

    @Test
    public void workbookWithoutPeriodsSheetIsEmpty() throws Exception {
        byte[] x = new XlsxFixture().sheet("Calendar", new Object[]{"start", "end"}, new Object[]{"2026-01-01", "2026-01-03"}).build();
        ImportBook b = ImportBook.read(x, TODAY, 5);
        assertNull(b.periods);
        assertTrue(b.isEmpty());
    }

    @Test
    public void dates1904AreShifted() throws Exception {
        XlsxFixture f = new XlsxFixture();
        f.date1904 = true;
        f.sheet("Periods", HEAD, new Object[]{(double) (XlsxFixture.serial(d(3, 1)) - 1462), (double) (XlsxFixture.serial(d(3, 5)) - 1462)});
        ImportBook b = ImportBook.read(f.build(), TODAY, 5);
        assertEquals(d(3, 1), b.periods.periods.get(0)[0]);
        assertEquals(d(3, 5), b.periods.periods.get(0)[1]);
    }

    @Test
    public void importingTwiceAddsNothing() throws Exception {
        ImportBook b = ImportBook.read(sample(false), TODAY, 5);
        AppData data = new AppData();
        data.days.add(d(0, 5));                                   // one day already marked
        assertEquals(13, b.newPeriodDays(data));
        assertEquals(13, b.apply(data)[0]);
        assertEquals(0, b.apply(data)[0]);
        assertEquals(0, b.newPeriodDays(data));
        assertEquals(14, data.days.size());
    }

    @Test
    public void csvStillWorksAndNotAnExcelFileFails() throws Exception {
        ImportBook b = ImportBook.read("start,end\n2026-03-12,2026-03-16\n".getBytes("UTF-8"), TODAY, 5);
        assertTrue(!b.xlsx);
        assertEquals(1, b.periods.periods.size());
        try {
            ImportBook.read("PK\u0003\u0004 definitely not a zip".getBytes("UTF-8"), TODAY, 5);
            fail("should not read a broken zip");
        } catch (IOException expected) { /* fine */ }
    }

    @Test
    public void cellDatesAndTimes() {
        assertEquals(d(0, 5), XlsxReader.cellDay("2026-01-05"));
        assertEquals(d(0, 5), XlsxReader.cellDay("2026-01-05T21:30:00+03:00"));
        assertEquals(d(0, 5), XlsxReader.cellDay(String.valueOf(XlsxFixture.serial(d(0, 5)))));
        assertEquals(d(0, 5), XlsxReader.cellDay(XlsxFixture.serial(d(0, 5)) + ".75"));
        assertEquals(d(0, 7), XlsxReader.cellDay("2026-1-7"));
        assertEquals(d(0, 7), XlsxReader.cellDay("2026/01/07"));
        assertEquals(AppData.NONE, XlsxReader.cellDay("2026-02-31"));
        assertEquals(AppData.NONE, XlsxReader.cellDay("12"));
        assertEquals(AppData.NONE, XlsxReader.cellDay(""));
        assertEquals(21 * 60 + 30, XlsxReader.cellMinute("21:30"));
        assertEquals(21 * 60 + 30, XlsxReader.cellMinute("21:30:00"));
        assertEquals(21 * 60 + 30, XlsxReader.cellMinute("0.8958333333333334"));
        assertEquals(9 * 60, XlsxReader.cellMinute(XlsxFixture.serial(d(0, 5)) + ".375"));
        assertEquals(-1, XlsxReader.cellMinute("25:00"));
        assertEquals(0, XlsxReader.columnOf("A"));
        assertEquals(26, XlsxReader.columnOf("AA1"));
    }

    @Test
    public void readerKeepsCellsInTheirColumns() throws Exception {
        byte[] x = new XlsxFixture().sheet("S", new Object[]{"a", null, "c"}).build();
        XlsxReader.Book book = XlsxReader.read(x);
        String[] row = book.sheet("s").get(0);
        assertNotNull(row);
        assertEquals(3, row.length);
        assertEquals("", row[1]);
        assertEquals("c", row[2]);
    }

    /** A real file written by a spreadsheet library (openpyxl), with fake dates: dates as Excel serials, absolute sheet paths. */
    @Test
    public void readsAFileWrittenByARealSpreadsheetLibrary() throws Exception {
        byte[] x;
        try (java.io.InputStream in = getClass().getResourceAsStream("/fake_import.xlsx")) {
            x = new java.io.ByteArrayOutputStream() {{ byte[] b = new byte[4096]; for (int n; (n = in.read(b)) > 0; ) write(b, 0, n); }}.toByteArray();
        }
        ImportBook b = ImportBook.read(x, TODAY, 5);
        assertEquals(3, b.periods.periods.size());
        assertEquals(d(0, 5), b.periods.periods.get(0)[0]);
        assertEquals(d(0, 9), b.periods.periods.get(0)[1]);
        assertEquals(d(1, 2), b.periods.periods.get(1)[0]);
        assertEquals(d(2, 7), b.periods.periods.get(2)[1]);
        assertTrue(b.periods.badLines.isEmpty());
    }

    // ---------- Intimacy and Habits ----------
    private static final String[] IHEAD = {"date", "time", "utc_offset", "datetime_iso8601", "epoch_ms", "protection", "pulled_out",
            "she_took", "she_took_details", "fertile_window_estimate", "note", "night_date", "nth_in_night", "times_that_night"};
    private static final String[] HHEAD = {"date", "period_day", "flow", "mood", "symptoms", "sleep", "alcohol", "exercise", "note"};

    @Test
    public void readsIntimacyAndHabitsSheets() throws Exception {
        XlsxFixture f = new XlsxFixture();
        f.sheet("Intimacy", IHEAD,
                new Object[]{"2026-01-20", "21:30", "+03:00", null, null, "Protected", "Not applicable", "None", null, null, "'=fake, note", null, null, null},
                new Object[]{(double) XlsxFixture.serial(d(0, 21)), 0.03125, null, null, null, "Unprotected", "Yes", "Other", "fake vitamins"}, // 00:45 as an Excel time
                new Object[]{(double) XlsxFixture.serial(d(0, 22)) + 0.5, null},                                                                   // date and time in one cell: 12:00
                new Object[]{"2026-01-20", "21:30"},                                                                                              // same moment again
                new Object[]{"nope", "21:30"},                                                                                                    // bad
                new Object[]{"2027-01-01", "10:00"});                                                                                             // future
        f.sheet("Habits", HHEAD,
                new Object[]{"2026-01-06", "yes", "Medium", "calm", "Cramps; tired; Hiccups", "7-8 h", "None", "Light", "fake note"},
                new Object[]{"2026-01-07", "no", null, "Happy"},
                new Object[]{"2026-01-08", "no", "Purple", null},                                                                                 // nothing usable
                new Object[]{"2026-01-06", null, null, null, null, null, null, null, "second note ignored"});                                   // same day again
        ImportBook b = ImportBook.read(f.build(), TODAY, 5);
        assertEquals(3, b.intim.size());
        assertEquals(2, b.intimBad.size());
        Encounter e = b.intim.get(0);
        assertEquals(d(0, 20), e.day);
        assertEquals(21 * 60 + 30, e.minute);
        assertEquals(180, e.tzMin);
        assertEquals(Encounter.PROT_YES, e.prot);
        assertEquals(Encounter.PULL_NA, e.pull);
        assertEquals(Encounter.MED_NOTHING, e.med);
        assertEquals("=fake, note", e.note);                                  // the export's apostrophe is removed
        Encounter e2 = b.intim.get(1);
        assertEquals(45, e2.minute);
        assertEquals(Encounter.PROT_NO, e2.prot);
        assertEquals(Encounter.PULL_YES, e2.pull);
        assertEquals(Encounter.MED_OTHER, e2.med);
        assertEquals("fake vitamins", e2.medText);
        assertEquals(12 * 60, b.intim.get(2).minute);
        assertEquals(2, b.habits.size());                                     // the day with nothing usable is left out
        ImportBook.HabitRow h = b.habits.get(0);
        assertEquals(d(0, 6), h.day);
        assertEquals("Medium", h.flow);
        assertEquals("Calm", h.mood);
        assertEquals("7\u20138 h", h.sleep);
        assertEquals("fake note", h.note);
        assertEquals(2, h.symptoms.size());                                   // Hiccups is not one of the choices
        assertTrue(h.symptoms.contains("Tired"));
        assertEquals(0, b.habitsBad.size());
    }

    @Test
    public void mergeNeverWipesOrDuplicates() throws Exception {
        XlsxFixture f = new XlsxFixture();
        f.sheet("Intimacy", IHEAD,
                new Object[]{"2026-01-20", "21:30", null, null, null, "Protected"},
                new Object[]{"2026-01-20", "23:00", null, null, null, "Unprotected"});
        f.sheet("Habits", HHEAD,
                new Object[]{"2026-01-06", null, "Medium", "Calm", "Cramps", "7-8 h", null, null, "from file"});
        ImportBook b = ImportBook.read(f.build(), TODAY, 5);

        AppData data = new AppData();
        Encounter mine = new Encounter(d(0, 20), 21 * 60 + 30, Encounter.PROT_NO, "mine");   // same moment: kept as it is
        data.enc.add(mine);
        DayLog l = data.logFor(d(0, 6));
        l.mood = "Sad";
        l.note = "my note";
        l.symptoms.add("Headache");

        assertEquals(1, b.newIntimacy(data));
        assertEquals(1, b.habitDaysToFill(data));
        assertTrue(b.summary(data).contains("Intimacy: 2 entries, 1 new"));
        int[] added = b.apply(data);
        assertEquals(1, added[1]);
        assertEquals(1, added[2]);
        assertEquals(2, data.enc.size());
        assertEquals(Encounter.PROT_NO, mine.prot);
        assertEquals("mine", mine.note);
        assertEquals("Sad", l.mood);                  // not overwritten
        assertEquals("my note", l.note);
        assertEquals("Medium", l.flow);               // filled in
        assertEquals("7\u20138 h", l.sleep);
        assertTrue(l.symptoms.contains("Headache") && l.symptoms.contains("Cramps"));

        int[] again = b.apply(data);                  // second time: nothing changes
        assertEquals(0, again[1]);
        assertEquals(0, again[2]);
        assertEquals(2, data.enc.size());
    }

    @Test
    public void csvExportsOfIntimacyAndHabitsComeBackIn() throws Exception {
        AppData src = new AppData();
        Encounter e = new Encounter(d(0, 20), 22 * 60 + 5, Encounter.PROT_YES, "fake, \"quoted\" note");
        e.pull = Encounter.PULL_NO;
        e.med = Encounter.MED_DAILY;
        src.enc.add(e);
        DayLog l = src.logFor(d(0, 6));
        l.flow = "Heavy";
        l.symptoms.add("Cramps");
        l.symptoms.add("Back pain");
        l.sleep = "9+ h";
        l.note = "fake\nnote";
        ImportBook a = ImportBook.read(ExportCsv.intimacy(src, TODAY).getBytes("UTF-8"), TODAY, 5);
        assertEquals(1, a.intim.size());
        Encounter back = a.intim.get(0);
        assertEquals(e.day, back.day);
        assertEquals(e.minute, back.minute);
        assertEquals(e.tzMin, back.tzMin);
        assertEquals(Encounter.PROT_YES, back.prot);
        assertEquals(Encounter.PULL_NO, back.pull);
        assertEquals(Encounter.MED_DAILY, back.med);
        assertEquals("fake, \"quoted\" note", back.note);
        ImportBook h = ImportBook.read(ExportCsv.habits(src, TODAY).getBytes("UTF-8"), TODAY, 5);
        assertEquals(1, h.habits.size());
        assertEquals("Heavy", h.habits.get(0).flow);
        assertEquals("9+ h", h.habits.get(0).sleep);
        assertEquals(2, h.habits.get(0).symptoms.size());
        assertEquals("fake\nnote", h.habits.get(0).note);
        assertNull(h.periods);
    }

    @Test
    public void theRealLibraryFileAlsoHasIntimacyAndHabits() throws Exception {
        byte[] x;
        try (java.io.InputStream in = getClass().getResourceAsStream("/fake_import.xlsx")) {
            x = new java.io.ByteArrayOutputStream() {{ byte[] b = new byte[4096]; for (int n; (n = in.read(b)) > 0; ) write(b, 0, n); }}.toByteArray();
        }
        ImportBook b = ImportBook.read(x, TODAY, 5);
        assertEquals(3, b.intim.size());
        assertEquals(21 * 60 + 30, b.intim.get(0).minute);
        assertEquals(45, b.intim.get(1).minute);                       // a date-time cell: 00:45
        assertEquals(23 * 60 + 10, b.intim.get(2).minute);             // a time cell
        assertEquals("fake, with comma", b.intim.get(1).note);
        assertEquals("vitamins", b.intim.get(2).medText);
        assertEquals(2, b.habits.size());
        assertEquals("Medium", b.habits.get(0).flow);
        assertEquals(d(0, 7), b.habits.get(1).day);                    // "2026-01-7" (one-digit day)
    }
}
