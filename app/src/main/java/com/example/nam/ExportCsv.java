package com.example.nam;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Builds the CSV files for "Export". Plain text, UTF-8 with a BOM so Excel shows letters like "–" right. */
public final class ExportCsv {
    private static final String BOM = "\uFEFF";
    private static final String EOL = "\r\n";

    private ExportCsv() {}

    /** One zip with summary.csv, periods.csv, intimacy.csv and habits.csv. */
    public static byte[] zip(AppData d, int today) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            put(z, "summary.csv", summary(d, today));
            put(z, "periods.csv", periods(d, today));
            put(z, "intimacy.csv", intimacy(d, today));
            put(z, "habits.csv", habits(d, today));
        }
        return out.toByteArray();
    }

    /** One zip with a folder per partner (name -> data), each with the same four files. */
    public static byte[] zipAll(java.util.Map<String, AppData> spaces, int today) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        java.util.Set<String> used = new java.util.HashSet<>();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (java.util.Map.Entry<String, AppData> e : spaces.entrySet()) {
                String dir = folder(e.getKey());
                for (int i = 2; !used.add(dir); i++) dir = folder(e.getKey()) + "_" + i;
                AppData d = e.getValue();
                put(z, dir + "/summary.csv", summary(d, today));
                put(z, dir + "/periods.csv", periods(d, today));
                put(z, dir + "/intimacy.csv", intimacy(d, today));
                put(z, dir + "/habits.csv", habits(d, today));
            }
        }
        return out.toByteArray();
    }

    /** A safe folder or file name part. */
    public static String folder(String name) {
        String f = name == null ? "" : name.trim().replaceAll("[^\\p{L}\\p{N}._-]+", "_");
        return f.isEmpty() ? "partner" : f;
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    public static byte[] bytes(String csv) { return csv.getBytes(StandardCharsets.UTF_8); }

    public static String summary(AppData d, int today) {
        CycleLogic.Result r = CycleLogic.calc(d, today);
        StringBuilder b = new StringBuilder(BOM);
        row(b, "item", "value");
        row(b, "exported_at", nowIso());
        row(b, "periods_logged", String.valueOf(r.periods.size()));
        row(b, "average_cycle_days", String.valueOf(r.avgCycle));
        row(b, "average_period_days", String.valueOf(r.avgPeriod));
        row(b, "usual_cycle_days_setting", String.valueOf(d.cyc));
        row(b, "usual_period_days_setting", String.valueOf(d.per));
        row(b, "next_period_expected", r.hasData() ? CycleLogic.iso(r.next) : "");
        row(b, "intimacy_entries", String.valueOf(d.enc.size()));
        row(b, "intimacy_nights", String.valueOf(d.nightCounts().size()));
        row(b, "habit_days", String.valueOf(d.logs.size()));
        row(b, "note", "Fertile-window values are estimates from averages. They are not a birth control method.");
        return b.toString();
    }

    public static String periods(AppData d, int today) {
        CycleLogic.Result r = CycleLogic.calc(d, today);
        StringBuilder b = new StringBuilder(BOM);
        row(b, "start", "end", "length_days", "cycle_length_days", "still_on");
        for (CycleLogic.Period p : r.periods) {
            row(b, CycleLogic.iso(p.start), p.open ? "" : CycleLogic.iso(p.end), String.valueOf(p.len),
                    p.cycle > 0 ? String.valueOf(p.cycle) : "", p.open ? "yes" : "no");
        }
        return b.toString();
    }

    /** Oldest first. Every moment is given as local date, local time, offset, ISO 8601 and epoch milliseconds. */
    public static String intimacy(AppData d, int today) {
        CycleLogic.Result r = CycleLogic.calc(d, today);
        StringBuilder b = new StringBuilder(BOM);
        row(b, "date", "time", "utc_offset", "datetime_iso8601", "epoch_ms", "protection", "pulled_out",
                "she_took", "she_took_details", "fertile_window_estimate", "note", "night_date", "nth_in_night", "times_that_night");
        List<Encounter> list = new ArrayList<>(d.enc);
        Collections.sort(list, (x, y) -> Long.compare(x.key(), y.key()));
        for (Encounter e : list) {
            int a = Math.abs(e.tzMin);
            String off = (e.tzMin < 0 ? "-" : "+") + String.format(java.util.Locale.ENGLISH, "%02d:%02d", a / 60, a % 60);
            String took = e.med == Encounter.MED_NOTHING ? "None" : e.med == Encounter.MED_DAILY ? "Daily pill"
                    : e.med == Encounter.MED_EMERGENCY ? "Emergency pill" : e.med == Encounter.MED_OTHER ? "Other" : "";
            row(b, CycleLogic.iso(e.day), Encounter.saveTime(e.minute), off, e.isoWithOffset(), String.valueOf(e.epochMillis()),
                    e.protText() == null ? "" : e.protText(), e.pullText() == null ? "" : e.pullText(),
                    took, e.med == Encounter.MED_OTHER && e.medText != null ? safe(e.medText) : "",
                    CycleLogic.inFertileWindow(r, e.day) ? "yes" : "no", e.hasNote() ? safe(e.note.trim()) : "",
                    // times after midnight and before 06:00 belong to the night before
                    CycleLogic.iso(e.night()), String.valueOf(d.nthInNight(e)), String.valueOf(d.encOnNight(e.night()).size()));
        }
        return b.toString();
    }

    public static String habits(AppData d, int today) {
        CycleLogic.Result r = CycleLogic.calc(d, today);
        StringBuilder b = new StringBuilder(BOM);
        row(b, "date", "period_day", "flow", "mood", "symptoms", "sleep", "alcohol", "exercise", "note");
        for (int day : new TreeSet<>(d.logs.keySet())) {
            DayLog l = d.logs.get(day);
            row(b, CycleLogic.iso(day), r.all.contains(day) ? "yes" : "no", nz(l.flow), nz(l.mood),
                    safe(String.join("; ", l.symptoms)), nz(l.sleep), nz(l.alcohol), nz(l.exercise),
                    l.note == null ? "" : safe(l.note.trim()));
        }
        return b.toString();
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /** Stops a spreadsheet from running text that starts with = + - @ as a formula. */
    static String safe(String s) {
        if (s == null || s.isEmpty()) return "";
        char c = s.charAt(0);
        return c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r' ? "'" + s : s;
    }

    private static void row(StringBuilder b, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) b.append(',');
            b.append(quote(cells[i]));
        }
        b.append(EOL);
    }

    static String quote(String s) {
        if (s == null) return "";
        if (s.indexOf(',') < 0 && s.indexOf('"') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0) return s;
        return '"' + s.replace("\"", "\"\"") + '"';
    }

    private static String nowIso() {
        Calendar c = Calendar.getInstance();
        int off = TimeZone.getDefault().getOffset(c.getTimeInMillis()) / 60000, a = Math.abs(off);
        return String.format(java.util.Locale.ENGLISH, "%04d-%02d-%02dT%02d:%02d:%02d%s%02d:%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND), off < 0 ? "-" : "+", a / 60, a % 60);
    }
}
