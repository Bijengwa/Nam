package com.example.nam;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Builds a tiny .xlsx in memory for tests. Cells: String (shared or inline text), Number, or null (empty). */
final class XlsxFixture {
    private final List<String> names = new ArrayList<>();
    private final List<Object[][]> sheets = new ArrayList<>();
    private final List<String> shared = new ArrayList<>();
    boolean date1904;
    boolean inline;   // write text as inline strings instead of shared strings

    XlsxFixture sheet(String name, Object[]... rows) {
        names.add(name);
        sheets.add(rows);
        return this;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String col(int i) {
        StringBuilder b = new StringBuilder();
        for (i++; i > 0; i = (i - 1) / 26) b.insert(0, (char) ('A' + (i - 1) % 26));
        return b.toString();
    }

    byte[] build() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            put(z, "[Content_Types].xml", "<?xml version=\"1.0\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>");
            StringBuilder wb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                    + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
            if (date1904) wb.append("<workbookPr date1904=\"1\"/>");
            wb.append("<sheets>");
            StringBuilder rels = new StringBuilder("<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
            for (int i = 0; i < names.size(); i++) {
                wb.append("<sheet name=\"").append(esc(names.get(i))).append("\" sheetId=\"").append(i + 1).append("\" r:id=\"rId").append(i + 1).append("\"/>");
                rels.append("<Relationship Id=\"rId").append(i + 1).append("\" Type=\"worksheet\" Target=\"worksheets/sheet").append(i + 1).append(".xml\"/>");
            }
            wb.append("</sheets></workbook>");
            rels.append("</Relationships>");
            for (int i = 0; i < sheets.size(); i++) put(z, "xl/worksheets/sheet" + (i + 1) + ".xml", sheetXml(sheets.get(i)));
            put(z, "xl/workbook.xml", wb.toString());
            put(z, "xl/_rels/workbook.xml.rels", rels.toString());
            if (!inline) {
                StringBuilder ss = new StringBuilder("<?xml version=\"1.0\"?><sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
                for (String s : shared) ss.append("<si><r><t xml:space=\"preserve\">").append(esc(s)).append("</t></r><rPh><t>ignored</t></rPh></si>");
                ss.append("</sst>");
                put(z, "xl/sharedStrings.xml", ss.toString());
            }
        }
        return out.toByteArray();
    }

    private String sheetXml(Object[][] rows) {
        StringBuilder b = new StringBuilder("<?xml version=\"1.0\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        for (int r = 0; r < rows.length; r++) {
            b.append("<row r=\"").append(r + 1).append("\">");
            for (int c = 0; c < rows[r].length; c++) {
                Object v = rows[r][c];
                if (v == null) continue; // skipped: the reader must use the cell reference
                String ref = col(c) + (r + 1);
                if (v instanceof Number) {
                    b.append("<c r=\"").append(ref).append("\" s=\"1\"><v>").append(v).append("</v></c>");
                } else if (inline) {
                    b.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t>").append(esc(v.toString())).append("</t></is></c>");
                } else {
                    shared.add(v.toString());
                    b.append("<c r=\"").append(ref).append("\" t=\"s\"><v>").append(shared.size() - 1).append("</v></c>");
                }
            }
            b.append("</row>");
        }
        return b.append("</sheetData></worksheet>").toString();
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    /** The Excel serial of a day number (as written by Excel for a date cell). */
    static int serial(int day) { return day + 25569; }
}
