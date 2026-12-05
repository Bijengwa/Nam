package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExportCsvTest {
    private static final int S = CycleLogic.dayOf(2026, 0, 1);

    @Test
    public void quotingAndFormulaGuard() {
        assertEquals("plain", ExportCsv.quote("plain"));
        assertEquals("\"a,b\"", ExportCsv.quote("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", ExportCsv.quote("say \"hi\""));
        assertEquals("'=1+1", ExportCsv.safe("=1+1"));
        assertEquals("ok", ExportCsv.safe("ok"));
    }

    @Test
    public void intimacyRowHasEveryField() {
        AppData d = new AppData();
        Encounter e = new Encounter(S, 21 * 60 + 30, Encounter.PROT_NO, "late, \"quiet\"");
        e.tzMin = 180;
        e.pull = Encounter.PULL_YES;
        e.med = Encounter.MED_OTHER;
        e.medText = "herbal";
        d.enc.add(e);
        String csv = ExportCsv.intimacy(d, S + 1);
        String[] lines = csv.replace("\uFEFF", "").split("\r\n");
        assertEquals("date,time,utc_offset,datetime_iso8601,epoch_ms,protection,pulled_out,she_took,she_took_details,fertile_window_estimate,note,night_date,nth_in_night,times_that_night", lines[0]);
        assertTrue(lines[1], lines[1].startsWith("2026-01-01,21:30,+03:00,2026-01-01T21:30:00+03:00," + e.epochMillis()
                + ",Unprotected,Yes,Other,herbal,no,\"late, \"\"quiet\"\"\",2026-01-01,1,1"));
    }

    @Test
    public void habitsRow() {
        AppData d = new AppData();
        DayLog l = d.logFor(S);
        l.mood = "Calm";
        l.symptoms.add("Cramps");
        l.symptoms.add("Tired");
        l.sleep = "7–8 h";
        String csv = ExportCsv.habits(d, S + 1).replace("\uFEFF", "");
        assertTrue(csv, csv.contains("2026-01-01,no,,Calm,Cramps; Tired,7–8 h,,,"));
    }

    @Test
    public void zipAllHasOneFolderPerPartner() throws Exception {
        java.util.Map<String, AppData> m = new java.util.LinkedHashMap<>();
        m.put("Amina", new AppData());
        m.put("Neema / N", new AppData());
        m.put("Amina ", new AppData());
        byte[] z = ExportCsv.zipAll(m, CycleLogic.dayOf(2026, 11, 5));
        java.util.List<String> names = new java.util.ArrayList<>();
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(z))) {
            for (java.util.zip.ZipEntry e; (e = in.getNextEntry()) != null; ) names.add(e.getName());
        }
        org.junit.Assert.assertEquals(12, names.size());
        org.junit.Assert.assertTrue(names.contains("Amina/periods.csv"));
        org.junit.Assert.assertTrue(names.contains("Neema_N/intimacy.csv"));
        org.junit.Assert.assertTrue(names.contains("Amina_2/habits.csv"));
    }

    @Test
    public void timesAfterMidnightCountTowardTheNightBefore() {
        AppData d = new AppData();
        d.enc.add(new Encounter(S, 22 * 60, Encounter.PROT_YES, null));          // Thu 22:00
        d.enc.add(new Encounter(S + 1, 60 + 30, Encounter.PROT_NONE, null));     // Fri 01:30 -> Thu night
        d.enc.add(new Encounter(S + 1, 5 * 60 + 59, Encounter.PROT_NONE, null)); // Fri 05:59 -> Thu night
        d.enc.add(new Encounter(S + 1, 6 * 60, Encounter.PROT_NONE, null));      // Fri 06:00 -> Fri
        d.sortEnc();
        assertEquals(3, (int) d.nightCounts().get(S));
        assertEquals(1, (int) d.nightCounts().get(S + 1));
        assertEquals(2, d.nightsNewestFirst().size());
        assertEquals(S + 1, d.nightsNewestFirst().get(0).get(0).night());
        String[] lines = ExportCsv.intimacy(d, S + 2).replace("\uFEFF", "").split("\r\n");
        assertTrue(lines[2], lines[2].startsWith("2026-01-02,01:30,"));
        assertTrue(lines[2], lines[2].endsWith(",2026-01-01,2,3"));
        assertTrue(lines[3], lines[3].endsWith(",2026-01-01,3,3"));
        assertTrue(lines[4], lines[4].endsWith(",2026-01-02,1,1"));
        assertEquals("1st", Encounter.ordinal(1));
        assertEquals("2nd", Encounter.ordinal(2));
        assertEquals("3rd", Encounter.ordinal(3));
        assertEquals("11th", Encounter.ordinal(11));
        assertEquals("22nd", Encounter.ordinal(22));
    }
}
