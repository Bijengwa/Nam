package com.example.nam;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * A small reader for .xlsx files, without a spreadsheet library. An .xlsx is a zip of XML files:
 * xl/workbook.xml lists the sheets, xl/_rels/workbook.xml.rels says which file is which sheet,
 * xl/sharedStrings.xml holds the text, and each sheet is a list of rows of cells.
 * Every cell comes back as text. A date cell is its Excel serial number (see {@link #cellDay}).
 */
public final class XlsxReader {
    private XlsxReader() {}

    private static final int MAX_ENTRY = 20_000_000;   // bytes of one unpacked XML file
    private static final int MAX_TOTAL = 60_000_000;   // bytes unpacked in all
    private static final int MAX_ROWS = 50_000;
    private static final int MAX_COLS = 60;

    /** Sheet name -> rows (each row a list of cell texts, "" for an empty cell), in workbook order. */
    public static final class Book {
        public final Map<String, List<String[]>> sheets = new LinkedHashMap<>();
        /** The workbook counts days from 1904 (old Mac Excel). */
        public boolean date1904;

        /** The rows of the sheet with this name (ignoring case and spaces at the ends), or null. */
        public List<String[]> sheet(String name) {
            for (Map.Entry<String, List<String[]>> e : sheets.entrySet()) {
                if (e.getKey().trim().equalsIgnoreCase(name)) return e.getValue();
            }
            return null;
        }
    }

    /** True when the bytes start like a zip file ("PK"). */
    public static boolean looksLikeZip(byte[] b) {
        return b != null && b.length > 4 && b[0] == 'P' && b[1] == 'K';
    }

    public static Book read(byte[] bytes) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        int total = 0;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (e.isDirectory() || !n.startsWith("xl/") || !n.endsWith(".xml") && !n.endsWith(".rels")) continue;
                byte[] data = readLimited(z, MAX_ENTRY);
                total += data.length;
                if (total > MAX_TOTAL) throw new IOException("file too large");
                files.put(n, data);
            }
        }
        byte[] wb = files.get("xl/workbook.xml");
        if (wb == null) throw new IOException("not an Excel workbook");
        Book book = new Book();
        List<String[]> sheetList = new ArrayList<>(); // {name, rId}
        try {
            readWorkbook(wb, sheetList, book);
            Map<String, String> targets = files.containsKey("xl/_rels/workbook.xml.rels")
                    ? readRels(files.get("xl/_rels/workbook.xml.rels")) : new HashMap<>();
            List<String> shared = files.containsKey("xl/sharedStrings.xml") ? readShared(files.get("xl/sharedStrings.xml")) : new ArrayList<>();
            int idx = 1;
            for (String[] s : sheetList) {
                String t = targets.get(s[1]);
                String path = t == null ? "xl/worksheets/sheet" + idx + ".xml"
                        : t.startsWith("/") ? t.substring(1) : "xl/" + t;
                idx++;
                byte[] sx = files.get(path);
                if (sx == null) continue;
                book.sheets.put(s[0], readSheet(sx, shared));
            }
        } catch (XmlPullParserException e) {
            throw new IOException("could not read the workbook: " + e.getMessage());
        }
        return book;
    }

    private static byte[] readLimited(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("file too large");
        }
        return out.toByteArray();
    }

    private static XmlPullParser parser(byte[] xml) throws XmlPullParserException {
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new ByteArrayInputStream(xml), StandardCharsets.UTF_8.name());
        return p;
    }

    private static String local(String name) {
        int i = name == null ? -1 : name.indexOf(':');
        return i < 0 ? name : name.substring(i + 1);
    }

    private static String attr(XmlPullParser p, String name) {
        for (int i = 0; i < p.getAttributeCount(); i++) {
            if (local(p.getAttributeName(i)).equals(name)) return p.getAttributeValue(i);
        }
        return null;
    }

    private static void readWorkbook(byte[] xml, List<String[]> out, Book book) throws XmlPullParserException, IOException {
        XmlPullParser p = parser(xml);
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev != XmlPullParser.START_TAG) continue;
            String n = local(p.getName());
            if (n.equals("sheet")) {
                String name = attr(p, "name"), id = attr(p, "id");
                if (name != null) out.add(new String[]{name, id == null ? "" : id});
            } else if (n.equals("workbookPr")) {
                String v = attr(p, "date1904");
                book.date1904 = "1".equals(v) || "true".equalsIgnoreCase(v);
            }
        }
    }

    private static Map<String, String> readRels(byte[] xml) throws XmlPullParserException, IOException {
        Map<String, String> m = new HashMap<>();
        XmlPullParser p = parser(xml);
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG && local(p.getName()).equals("Relationship")) {
                String id = attr(p, "Id"), t = attr(p, "Target");
                if (id != null && t != null) m.put(id, t);
            }
        }
        return m;
    }

    /** The text of each shared string, in order. Rich text runs are joined; phonetic hints are skipped. */
    private static List<String> readShared(byte[] xml) throws XmlPullParserException, IOException {
        List<String> out = new ArrayList<>();
        XmlPullParser p = parser(xml);
        StringBuilder cur = null;
        int skip = 0; // inside <rPh>
        boolean inT = false;
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                String n = local(p.getName());
                if (n.equals("si")) cur = new StringBuilder();
                else if (n.equals("rPh")) skip++;
                else if (n.equals("t") && cur != null && skip == 0) inT = true;
            } else if (ev == XmlPullParser.TEXT) {
                if (inT && cur != null) cur.append(p.getText());
            } else if (ev == XmlPullParser.END_TAG) {
                String n = local(p.getName());
                if (n.equals("t")) inT = false;
                else if (n.equals("rPh")) skip--;
                else if (n.equals("si") && cur != null) { out.add(cur.toString()); cur = null; }
            }
        }
        return out;
    }

    private static List<String[]> readSheet(byte[] xml, List<String> shared) throws XmlPullParserException, IOException {
        List<String[]> rows = new ArrayList<>();
        XmlPullParser p = parser(xml);
        List<String> row = null;
        int col = 0, nextCol = 0;
        String type = null;
        StringBuilder text = null;       // text of the current <v> or <is>
        boolean inV = false, inT = false, inIs = false;
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                String n = local(p.getName());
                switch (n) {
                    case "row": row = new ArrayList<>(); nextCol = 0; break;
                    case "c":
                        String ref = attr(p, "r");
                        col = ref == null ? nextCol : columnOf(ref);
                        type = attr(p, "t");
                        text = new StringBuilder();
                        break;
                    case "v": inV = true; break;
                    case "is": inIs = true; break;
                    case "t": if (inIs) inT = true; break;
                    default: break;
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (text != null && (inV || inT)) text.append(p.getText());
            } else if (ev == XmlPullParser.END_TAG) {
                String n = local(p.getName());
                switch (n) {
                    case "v": inV = false; break;
                    case "t": inT = false; break;
                    case "is": inIs = false; break;
                    case "c":
                        if (row != null && text != null && col < MAX_COLS) {
                            String v = text.toString();
                            if ("s".equals(type)) {
                                try {
                                    int i = Integer.parseInt(v.trim());
                                    v = i >= 0 && i < shared.size() ? shared.get(i) : "";
                                } catch (NumberFormatException e) { v = ""; }
                            } else if ("b".equals(type)) {
                                v = v.trim().equals("1") ? "TRUE" : "FALSE";
                            } else if ("e".equals(type)) {
                                v = "";
                            }
                            while (row.size() < col) row.add("");
                            if (row.size() == col) row.add(v); else row.set(col, v);
                        }
                        nextCol = col + 1;
                        text = null;
                        break;
                    case "row":
                        if (row != null && rows.size() < MAX_ROWS) rows.add(row.toArray(new String[0]));
                        row = null;
                        break;
                    default: break;
                }
            }
        }
        return rows;
    }

    /** "A" -> 0, "B" -> 1, "AA" -> 26. */
    static int columnOf(String ref) {
        int c = 0;
        for (int i = 0; i < ref.length(); i++) {
            char ch = ref.charAt(i);
            if (ch >= 'A' && ch <= 'Z') c = c * 26 + (ch - 'A' + 1);
            else if (ch >= 'a' && ch <= 'z') c = c * 26 + (ch - 'a' + 1);
            else break;
        }
        return Math.max(0, c - 1);
    }

    // ---------- cell values ----------
    private static final int SERIAL_1970 = 25569;   // Excel's day number of 1 Jan 1970
    private static final int SERIAL_MIN = 25569;    // 1970
    private static final int SERIAL_MAX = 73050;    // 2100

    /**
     * A day number (CycleLogic) from a date cell: "2026-02-09" (also with a time after it), or an Excel
     * date serial like 46062 or 46062.5. Returns AppData.NONE when it is not a date.
     */
    private static final java.util.regex.Pattern ISO_DAY = java.util.regex.Pattern.compile("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})(?:[T ].*)?$");

    public static int cellDay(String s, boolean date1904) {
        if (s == null) return AppData.NONE;
        s = s.trim().replace("\uFEFF", "");
        if (s.isEmpty()) return AppData.NONE;
        java.util.regex.Matcher m = ISO_DAY.matcher(s);
        if (m.matches()) {
            int mo = Integer.parseInt(m.group(2)), da = Integer.parseInt(m.group(3));
            if (mo >= 1 && mo <= 12 && da >= 1 && da <= 31) {
                int d = CycleLogic.dayOf(Integer.parseInt(m.group(1)), mo - 1, da);
                if (CycleLogic.cal(d).get(java.util.Calendar.DAY_OF_MONTH) == da) return d; // not 31 February
            }
            return AppData.NONE;
        }
        double v = number(s);
        if (Double.isNaN(v)) return AppData.NONE;
        double serial = v + (date1904 ? 1462 : 0);
        if (serial < SERIAL_MIN || serial >= SERIAL_MAX) return AppData.NONE;
        return (int) Math.floor(serial) - SERIAL_1970;
    }

    public static int cellDay(String s) { return cellDay(s, false); }

    /** Minutes after midnight from "21:30", "21:30:00" or an Excel time (0.8958 = 21:30, or a date with a time). -1 if none. */
    public static int cellMinute(String s) {
        if (s == null) return -1;
        s = s.trim();
        if (s.isEmpty()) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:.*[T ])?(\\d{1,2}):(\\d\\d)(?::\\d\\d(?:\\.\\d+)?)?(?:Z|[+-]\\d\\d:?\\d\\d)?$").matcher(s);
        if (m.matches()) {
            int h = Integer.parseInt(m.group(1)), min = Integer.parseInt(m.group(2));
            return h < 24 && min < 60 ? h * 60 + min : -1;
        }
        double v = number(s);
        if (Double.isNaN(v) || v < 0) return -1;
        double frac = v - Math.floor(v);
        int minute = (int) Math.round(frac * 1440);
        return minute % 1440;
    }

    private static double number(String s) {
        if (!s.matches("[0-9]+(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) return Double.NaN;
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }

    /** Lower-case, trimmed header names mapped to their column index. */
    public static Map<String, Integer> headerIndex(String[] header) {
        Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i < header.length; i++) {
            String h = header[i] == null ? "" : header[i].replace("\uFEFF", "").trim().toLowerCase(Locale.ENGLISH);
            if (!h.isEmpty() && !m.containsKey(h)) m.put(h, i);
        }
        return m;
    }
}
