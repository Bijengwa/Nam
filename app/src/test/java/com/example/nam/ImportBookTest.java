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
        assertEquals(13, b.apply(data));
        assertEquals(0, b.apply(data));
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
}
