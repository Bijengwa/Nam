package com.example.nam;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads past periods from a CSV file in the same format as the export (periods.csv):
 *   start,end,length_days,cycle_length_days,still_on
 *   2026-02-09,2026-02-15,7,31,no
 * Only start and end are needed. Dates are yyyy-MM-dd. A row with no end uses its length_days, or the
 * usual period length. Days after today are ignored.
 */
public final class ImportCsv {
    private ImportCsv() {}

    public static final class Result {
        /** {first day, last day} of each period found, oldest first. */
        public final List<int[]> periods = new ArrayList<>();
        /** Line numbers (1 = first line) that could not be read. */
        public final List<Integer> badLines = new ArrayList<>();
        /** A period that is still going on (its start), or AppData.NONE. */
        public int openStart = AppData.NONE;

        public int days() {
            int n = 0;
            for (int[] p : periods) n += p[1] - p[0] + 1;
            return n;
        }
    }

    public static Result periods(String text, int today, int usualLength) {
        Result out = new Result();
        if (text == null) return out;
        String[] lines = text.replace("\uFEFF", "").split("\r\n|\n|\r");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            String[] f = line.split("[,;\t]", -1);
            for (int k = 0; k < f.length; k++) f[k] = f[k].trim().replace("\"", "");
            row(out, f, i + 1, i == 0, today, usualLength, false);
        }
        java.util.Collections.sort(out.periods, (a, b) -> Integer.compare(a[0], b[0]));
        return out;
    }

    /** The same, from the rows of a spreadsheet sheet (first row = header). Dates may be Excel dates or yyyy-mm-dd text. */
    public static Result periodsFromRows(List<String[]> rows, int today, int usualLength, boolean date1904) {
        Result out = new Result();
        for (int i = 0; i < rows.size(); i++) {
            String[] f = rows.get(i).clone();
            boolean empty = true;
            for (int k = 0; k < f.length; k++) { f[k] = f[k] == null ? "" : f[k].trim(); if (!f[k].isEmpty()) empty = false; }
            if (empty) continue;
            row(out, f, i + 1, i == 0, today, usualLength, date1904);
        }
        java.util.Collections.sort(out.periods, (a, b) -> Integer.compare(a[0], b[0]));
        return out;
    }

    private static void row(Result out, String[] f, int lineNo, boolean first, int today, int usualLength, boolean d1904) {
        int start = XlsxReader.cellDay(f[0], d1904);
        if (start == AppData.NONE) {
            if (first || f[0].equalsIgnoreCase("start")) return; // the header
            out.badLines.add(lineNo);
            return;
        }
        int end = f.length > 1 ? XlsxReader.cellDay(f[1], d1904) : AppData.NONE;
        boolean stillOn = f.length > 4 && f[4].equalsIgnoreCase("yes");
        if (end == AppData.NONE && f.length > 1 && !f[1].isEmpty()) { out.badLines.add(lineNo); return; }
        if (end == AppData.NONE) {
            int len = usualLength;
            try { if (f.length > 2 && !f[2].isEmpty()) len = (int) Math.round(Double.parseDouble(f[2])); } catch (NumberFormatException ignored) { /* usual */ }
            end = stillOn ? today : start + Math.max(1, Math.min(14, len)) - 1;
        }
        if (end < start || end - start > 20 || start > today) { out.badLines.add(lineNo); return; }
        end = Math.min(end, today);
        if (stillOn && end == today) out.openStart = start;
        out.periods.add(new int[]{start, end});
    }

    /** Add the periods to the data (days already there stay). Returns how many new days were added. */
    public static int addTo(AppData d, Result r) {
        int added = 0;
        for (int[] p : r.periods) for (int day = p[0]; day <= p[1]; day++) if (d.days.add(day)) added++;
        if (r.openStart != AppData.NONE && d.open == AppData.NONE) d.open = r.openStart;
        return added;
    }
}
