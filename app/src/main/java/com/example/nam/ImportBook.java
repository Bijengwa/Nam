package com.example.nam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * What a picked file holds. An .xlsx is read sheet by sheet: the sheet named "Periods" (same columns as
 * the periods.csv export: start,end,length_days,cycle_length_days,still_on). Any other sheet
 * (Calendar, Coming up, How to ...) is ignored. A .csv is read as the periods.csv format.
 */
public final class ImportBook {
    /** Periods found, or null when the file has no periods. */
    public ImportCsv.Result periods;
    public boolean xlsx;

    private ImportBook() {}

    public static ImportBook read(byte[] bytes, int today, int usualPeriodLength) throws IOException {
        ImportBook b = new ImportBook();
        if (XlsxReader.looksLikeZip(bytes)) {
            b.xlsx = true;
            XlsxReader.Book book = XlsxReader.read(bytes);
            java.util.List<String[]> rows = book.sheet("Periods");
            if (rows != null) b.periods = ImportCsv.periodsFromRows(rows, today, usualPeriodLength, book.date1904);
        } else {
            String text = new String(bytes, StandardCharsets.UTF_8);
            b.periods = ImportCsv.periods(text, today, usualPeriodLength);
        }
        if (b.periods != null && b.periods.periods.isEmpty() && b.periods.badLines.isEmpty()) b.periods = null;
        return b;
    }

    public boolean isEmpty() { return periods == null || periods.periods.isEmpty(); }

    /** How many period days would be new for this data. */
    public int newPeriodDays(AppData d) {
        int n = 0;
        if (periods != null) for (int[] p : periods.periods) for (int day = p[0]; day <= p[1]; day++) if (!d.days.contains(day)) n++;
        return n;
    }

    /** Adds everything to the data without removing or changing what is there. Returns the new period days. */
    public int apply(AppData d) {
        return periods == null ? 0 : ImportCsv.addTo(d, periods);
    }
}
