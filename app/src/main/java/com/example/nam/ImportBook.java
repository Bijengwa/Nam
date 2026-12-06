package com.example.nam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a picked file holds. An .xlsx is read sheet by sheet, each with the same header row as the
 * matching CSV export:
 *  - "Periods":  start,end,length_days,cycle_length_days,still_on   (only start is needed)
 *  - "Intimacy": date,time,utc_offset,datetime_iso8601,epoch_ms,protection,pulled_out,she_took,she_took_details,...,note
 *  - "Habits":   date,period_day,flow,mood,symptoms,sleep,alcohol,exercise,note
 * Any other sheet (Calendar, Coming up, How to ...) is ignored. A .csv is read as whichever of the three
 * its header row says. Dates may be Excel dates or yyyy-mm-dd text; times may be Excel times or HH:mm.
 */
public final class ImportBook {
    /** Periods found, or null when the file has none. */
    public ImportCsv.Result periods;
    /** Intimacy entries found (oldest first as in the file), and the rows that could not be read. */
    public final List<Encounter> intim = new ArrayList<>();
    public final List<Integer> intimBad = new ArrayList<>();
    /** One entry per day with habit details, and the rows that could not be read. */
    public final List<HabitRow> habits = new ArrayList<>();
    public final List<Integer> habitsBad = new ArrayList<>();
    public boolean xlsx;

    private ImportBook() {}

    /** The habit details of one day in a file. */
    public static final class HabitRow {
        public int day;
        public String flow, mood, sleep, alcohol, exercise, note;
        public final Set<String> symptoms = new LinkedHashSet<>();

        /** Fills in what the log is missing. Never replaces a value that is already there. Returns true if anything was added. */
        boolean mergeInto(DayLog l) {
            boolean ch = false;
            if (blank(l.flow) && flow != null) { l.flow = flow; ch = true; }
            if (blank(l.mood) && mood != null) { l.mood = mood; ch = true; }
            if (blank(l.sleep) && sleep != null) { l.sleep = sleep; ch = true; }
            if (blank(l.alcohol) && alcohol != null) { l.alcohol = alcohol; ch = true; }
            if (blank(l.exercise) && exercise != null) { l.exercise = exercise; ch = true; }
            if (blank(l.note) && note != null) { l.note = note; ch = true; }
            if (l.symptoms.addAll(symptoms)) ch = true;
            return ch;
        }
    }

    private static boolean blank(String s) { return s == null || s.trim().isEmpty(); }

    public static ImportBook read(byte[] bytes, int today, int usualPeriodLength) throws IOException {
        ImportBook b = new ImportBook();
        if (XlsxReader.looksLikeZip(bytes)) {
            b.xlsx = true;
            XlsxReader.Book book = XlsxReader.read(bytes);
            List<String[]> rows = book.sheet("Periods");
            if (rows != null) b.periods = ImportCsv.periodsFromRows(rows, today, usualPeriodLength, book.date1904);
            rows = book.sheet("Intimacy");
            if (rows != null) b.readIntimacy(rows, today, book.date1904);
            rows = book.sheet("Habits");
            if (rows != null) b.readHabits(rows, today, book.date1904);
        } else {
            String text = new String(bytes, StandardCharsets.UTF_8).replace("\uFEFF", "");
            String head = firstLine(text).toLowerCase(Locale.ENGLISH);
            if (head.startsWith("date") && head.contains("time")) {
                b.readIntimacy(parseCsv(text), today, false);
            } else if (head.startsWith("date") && (head.contains("flow") || head.contains("mood") || head.contains("period_day"))) {
                b.readHabits(parseCsv(text), today, false);
            } else {
                b.periods = ImportCsv.periods(text, today, usualPeriodLength);
            }
        }
        if (b.periods != null && b.periods.periods.isEmpty() && b.periods.badLines.isEmpty()) b.periods = null;
        return b;
    }

    public boolean isEmpty() {
        return (periods == null || periods.periods.isEmpty()) && intim.isEmpty() && habits.isEmpty();
    }

    // ---------- Intimacy ----------
    private void readIntimacy(List<String[]> rows, int today, boolean d1904) {
        if (rows.isEmpty()) return;
        Map<String, Integer> h = XlsxReader.headerIndex(rows.get(0));
        if (!h.containsKey("date")) return;
        Set<Long> seen = new HashSet<>();
        for (int i = 1; i < rows.size(); i++) {
            String[] r = rows.get(i);
            if (empty(r)) continue;
            String dateCell = cell(r, h, "date");
            int day = XlsxReader.cellDay(dateCell, d1904);
            int minute = XlsxReader.cellMinute(cell(r, h, "time"));
            if (minute < 0 && hasTimePart(dateCell)) minute = XlsxReader.cellMinute(dateCell);
            if (day == AppData.NONE || minute < 0 || day > today) { intimBad.add(i + 1); continue; }
            if (!seen.add(day * 10_000L + minute)) continue; // the same moment twice in the file
            Encounter e = new Encounter(day, minute, Encounter.PROT_NONE, clean(cell(r, h, "note")));
            int tz = Encounter.parseOffset(cell(r, h, "utc_offset"));
            if (tz == Integer.MIN_VALUE) tz = Encounter.parseOffset(cell(r, h, "datetime_iso8601"));
            if (tz != Integer.MIN_VALUE && Math.abs(tz) <= 18 * 60) e.tzMin = tz;
            String prot = cell(r, h, "protection").toLowerCase(Locale.ENGLISH);
            e.prot = prot.equals("protected") || prot.equals("yes") ? Encounter.PROT_YES
                    : prot.equals("unprotected") || prot.equals("no") ? Encounter.PROT_NO : Encounter.PROT_NONE;
            String pull = cell(r, h, "pulled_out").toLowerCase(Locale.ENGLISH);
            e.pull = pull.equals("yes") ? Encounter.PULL_YES : pull.equals("no") ? Encounter.PULL_NO
                    : pull.startsWith("not applicable") || pull.equals("na") || pull.equals("n/a") ? Encounter.PULL_NA : Encounter.PULL_NONE;
            String med = cell(r, h, "she_took").toLowerCase(Locale.ENGLISH);
            e.med = med.equals("none") ? Encounter.MED_NOTHING : med.startsWith("daily") ? Encounter.MED_DAILY
                    : med.startsWith("emergency") ? Encounter.MED_EMERGENCY : med.equals("other") ? Encounter.MED_OTHER : Encounter.MED_NONE;
            if (e.med == Encounter.MED_OTHER) e.medText = clean(cell(r, h, "she_took_details"));
            intim.add(e);
        }
    }

    /** True when a date cell also carries a time (an Excel date with a fraction, or ISO text with a time). */
    private static boolean hasTimePart(String s) {
        if (s == null) return false;
        s = s.trim();
        return s.contains(":") || s.matches("[0-9]+\\.[0-9]*[1-9][0-9]*");
    }

    /** Removes the apostrophe the export puts in front of text that starts with = + - @ . */
    private static String clean(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.length() > 1 && s.charAt(0) == '\'' && "=+-@".indexOf(s.charAt(1)) >= 0) s = s.substring(1);
        return s.isEmpty() ? null : s;
    }

    // ---------- Habits ----------
    private void readHabits(List<String[]> rows, int today, boolean d1904) {
        if (rows.isEmpty()) return;
        Map<String, Integer> h = XlsxReader.headerIndex(rows.get(0));
        if (!h.containsKey("date")) return;
        java.util.Map<Integer, HabitRow> byDay = new java.util.TreeMap<>();
        for (int i = 1; i < rows.size(); i++) {
            String[] r = rows.get(i);
            if (empty(r)) continue;
            int day = XlsxReader.cellDay(cell(r, h, "date"), d1904);
            if (day == AppData.NONE || day > today) { habitsBad.add(i + 1); continue; }
            HabitRow hr = byDay.get(day);
            if (hr == null) { hr = new HabitRow(); hr.day = day; byDay.put(day, hr); }
            if (hr.flow == null) hr.flow = pick(DayLog.FLOW, cell(r, h, "flow"));
            if (hr.mood == null) hr.mood = pick(DayLog.MOOD, cell(r, h, "mood"));
            if (hr.sleep == null) hr.sleep = pick(DayLog.SLEEP, cell(r, h, "sleep"));
            if (hr.alcohol == null) hr.alcohol = pick(DayLog.ALCOHOL, cell(r, h, "alcohol"));
            if (hr.exercise == null) hr.exercise = pick(DayLog.EXERCISE, cell(r, h, "exercise"));
            if (hr.note == null) hr.note = clean(cell(r, h, "note"));
            for (String sy : cell(r, h, "symptoms").split("[;,]")) {
                String c = pick(DayLog.SYM, sy);
                if (c != null) hr.symptoms.add(c);
            }
        }
        for (HabitRow hr : byDay.values()) {
            if (hr.flow != null || hr.mood != null || hr.sleep != null || hr.alcohol != null || hr.exercise != null
                    || hr.note != null || !hr.symptoms.isEmpty()) habits.add(hr);
        }
    }

    /** The app's own spelling of a choice ("5-6 H" -> "5–6 h"), or null if it is not one of the choices. */
    private static String pick(String[] options, String v) {
        String n = norm(v);
        if (n.isEmpty()) return null;
        for (String o : options) if (norm(o).equals(n)) return o;
        return null;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ENGLISH).replace('\u2013', '-').replace('\u2014', '-').replaceAll("\\s+", " ");
    }

    // ---------- shared small helpers ----------
    private static boolean empty(String[] r) {
        for (String c : r) if (c != null && !c.trim().isEmpty()) return false;
        return true;
    }

    private static String cell(String[] r, Map<String, Integer> h, String name) {
        Integer i = h.get(name);
        return i == null || i >= r.length || r[i] == null ? "" : r[i].trim();
    }

    private static String firstLine(String text) {
        for (String l : text.split("\r\n|\n|\r")) if (!l.trim().isEmpty()) return l.trim();
        return "";
    }

    /** CSV with quotes (a cell may hold commas, quotes and line breaks). The separator , ; or tab is taken from the first line. */
    static List<String[]> parseCsv(String text) {
        String head = firstLine(text);
        char sep = ',';
        int best = count(head, ',');
        if (count(head, ';') > best) { sep = ';'; best = count(head, ';'); }
        if (count(head, '\t') > best) sep = '\t';
        List<String[]> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length() && rows.size() < 50_000; i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cur.append('"'); i++; } else quoted = false;
                } else cur.append(c);
            } else if (c == '"') {
                quoted = true;
            } else if (c == sep) {
                row.add(cur.toString()); cur.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cur.toString()); cur.setLength(0);
                rows.add(row.toArray(new String[0])); row = new ArrayList<>();
            } else cur.append(c);
        }
        if (cur.length() > 0 || !row.isEmpty()) { row.add(cur.toString()); rows.add(row.toArray(new String[0])); }
        return rows;
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    // ---------- preview and apply ----------
    /** How many period days would be new for this data. */
    public int newPeriodDays(AppData d) {
        int n = 0;
        if (periods != null) for (int[] p : periods.periods) for (int day = p[0]; day <= p[1]; day++) if (!d.days.contains(day)) n++;
        return n;
    }

    private static boolean has(AppData d, Encounter e) {
        for (Encounter x : d.enc) if (x.day == e.day && x.minute == e.minute) return true;
        return false;
    }

    /** Intimacy entries that are not already there (same date and time). */
    public int newIntimacy(AppData d) {
        int n = 0;
        for (Encounter e : intim) if (!has(d, e)) n++;
        return n;
    }

    /** Days where the file would fill in something the log does not have yet. */
    public int habitDaysToFill(AppData d) {
        int n = 0;
        for (HabitRow hr : habits) {
            DayLog copy = new DayLog();
            DayLog old = d.logs.get(hr.day);
            if (old != null) {
                copy.flow = old.flow; copy.mood = old.mood; copy.sleep = old.sleep; copy.alcohol = old.alcohol;
                copy.exercise = old.exercise; copy.note = old.note; copy.symptoms.addAll(old.symptoms);
            }
            if (hr.mergeInto(copy)) n++;
        }
        return n;
    }

    /** Plain-words list of what was found, for the confirmation. */
    public String summary(AppData d) {
        List<String> lines = new ArrayList<>();
        if (periods != null && !periods.periods.isEmpty()) {
            int fresh = newPeriodDays(d);
            lines.add("Periods: " + periods.periods.size() + " (" + periods.days() + " days, from "
                    + CycleLogic.niceYear(periods.periods.get(0)[0]) + " to "
                    + CycleLogic.niceYear(periods.periods.get(periods.periods.size() - 1)[1]) + "), " + fresh + " new day" + (fresh == 1 ? "" : "s"));
        }
        if (!intim.isEmpty()) {
            int fresh = newIntimacy(d);
            lines.add("Intimacy: " + intim.size() + " entr" + (intim.size() == 1 ? "y" : "ies") + ", " + fresh + " new");
        }
        if (!habits.isEmpty()) {
            int fresh = habitDaysToFill(d);
            lines.add("Habits: " + habits.size() + " day" + (habits.size() == 1 ? "" : "s") + ", " + fresh + " with new details");
        }
        int bad = (periods == null ? 0 : periods.badLines.size()) + intimBad.size() + habitsBad.size();
        StringBuilder b = new StringBuilder(String.join("\n", lines));
        if (bad > 0) b.append("\n\n").append(bad).append(" row(s) could not be read and will be skipped.");
        return b.toString();
    }

    /** Adds everything without removing or changing what is there. Returns {new period days, new Intimacy entries, habit days filled in}. */
    public int[] apply(AppData d) {
        int pd = periods == null ? 0 : ImportCsv.addTo(d, periods);
        int ie = 0;
        for (Encounter e : intim) {
            if (has(d, e)) continue;
            d.enc.add(e);
            ie++;
        }
        if (ie > 0) d.sortEnc();
        int hd = 0;
        for (HabitRow hr : habits) {
            if (hr.mergeInto(d.logFor(hr.day))) hd++;
            d.cleanLog(hr.day);
        }
        return new int[]{pd, ie, hd};
    }
}
