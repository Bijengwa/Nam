package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ImportCsvTest {
    private static final int TODAY = CycleLogic.dayOf(2026, 11, 5);

    @Test
    public void readsItsOwnExport() {
        AppData d = new AppData();
        for (int i = 0; i < 6; i++) d.days.add(CycleLogic.dayOf(2026, 0, 3 + i));
        for (int i = 0; i < 4; i++) d.days.add(CycleLogic.dayOf(2026, 1, 1 + i));
        String csv = ExportCsv.periods(d, TODAY);
        ImportCsv.Result r = ImportCsv.periods(csv, TODAY, 5);
        assertEquals(2, r.periods.size());
        assertTrue(r.badLines.isEmpty());
        AppData back = new AppData();
        assertEquals(10, ImportCsv.addTo(back, r));
        assertEquals(d.days, back.days);
        assertEquals(0, ImportCsv.addTo(back, r)); // importing twice adds nothing
    }

    @Test
    public void toleratesSimpleFilesAndSkipsBadLines() {
        String csv = "start,end\r\n2026-03-12,2026-03-16\n\n2026-04-11;2026-04-15\nnot a date,x\n2026-05-14,2026-05-10\n2027-01-01,2027-01-05\n2026-06-22,,5,,no\n";
        ImportCsv.Result r = ImportCsv.periods(csv, TODAY, 5);
        assertEquals(3, r.periods.size());
        assertEquals(CycleLogic.dayOf(2026, 5, 26), r.periods.get(2)[1]); // no end: uses length_days
        assertEquals(3, r.badLines.size());                               // bad date, end before start, future
    }

    @Test
    public void periodStillOnStaysOpen() {
        String csv = "start,end,length_days,cycle_length_days,still_on\n2026-12-03,,3,,yes\n";
        ImportCsv.Result r = ImportCsv.periods(csv, TODAY, 5);
        AppData d = new AppData();
        ImportCsv.addTo(d, r);
        assertEquals(3, d.days.size());
        assertEquals(CycleLogic.dayOf(2026, 11, 3), d.open);
    }
}
