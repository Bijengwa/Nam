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
        assertEquals("date,time,utc_offset,datetime_iso8601,epoch_ms,protection,pulled_out,she_took,she_took_details,fertile_window_estimate,note", lines[0]);
        assertTrue(lines[1], lines[1].startsWith("2026-01-01,21:30,+03:00,2026-01-01T21:30:00+03:00," + e.epochMillis()
                + ",Unprotected,Yes,Other,herbal,no,\"late, \"\"quiet\"\"\""));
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
}
