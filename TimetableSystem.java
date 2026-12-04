import javax.swing.*;
import javax.swing.table.*;
import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import java.util.function.Predicate;
import java.util.zip.*;

/**
 * Course - Venue - Lecturer Timetable System (Swing GUI)
 *
 *  - Enter lecturers, venues and courses in the tabs.
 *  - Click "Generate timetable" to schedule without clashes.
 *  - View by class, lecturer or venue.
 *  - Export every view to Excel (.xlsx, one sheet per view) or PDF (one page per view).
 *
 * No external libraries: the .xlsx and .pdf files are written directly.
 *
 * Run:   javac TimetableSystem.java && java TimetableSystem
 * Test without a window:   java TimetableSystem --demo
 */
public class TimetableSystem {

    // ================= Timetable frame (edit to match your template) =================
    static final String[] DAYS = {"MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"};
    static final String[] PERIODS = {
        "08:00-09:00", "09:00-10:00", "10:00-11:00", "11:00-12:00", "12:00-13:00",
        "13:00-14:00", "14:00-15:00", "15:00-16:00", "16:00-17:00"
    };
    static final int MAX_BLOCK = 2; // longest continuous class, in hours

    // ================= Data classes =================
    static class Venue {
        final String name; final int capacity;
        Venue(String name, int capacity) { this.name = name; this.capacity = capacity; }
    }

    static class Course {
        final String code, title, lecturer, group; final int students, hours;
        Course(String code, String title, String lecturer, String group, int students, int hours) {
            this.code = code; this.title = title; this.lecturer = lecturer;
            this.group = group; this.students = students; this.hours = hours;
        }
    }

    static class Session {
        final Course course; final Venue venue; final int day, start, length;
        Session(Course c, Venue v, int day, int start, int length) {
            this.course = c; this.venue = v; this.day = day; this.start = start; this.length = length;
        }
    }

    static class Header {
        final String university, department, semester;
        Header(String u, String d, String s) { university = u; department = d; semester = s; }
    }

    static class Result {
        final List<Session> sessions = new ArrayList<>();
        final List<String> unplaced = new ArrayList<>();
    }

    // ================= Scheduler =================
    static Result schedule(List<Course> courses, List<Venue> venues) {
        Result r = new Result();
        List<Venue> vs = new ArrayList<>(venues);
        vs.sort(Comparator.comparingInt(v -> v.capacity)); // smallest suitable room first
        Map<String, boolean[][]> lec = new HashMap<>(), ven = new HashMap<>(), grp = new HashMap<>();

        List<Course> order = new ArrayList<>(courses);
        order.sort((a, b) -> b.students - a.students);     // biggest classes choose first

        for (Course c : order) {
            Set<Integer> usedDays = new HashSet<>();
            int remaining = c.hours;
            while (remaining > 0) {
                int block = Math.min(MAX_BLOCK, remaining);
                Session s = place(c, block, usedDays, vs, lec, ven, grp);
                if (s == null) s = place(c, block, Collections.<Integer>emptySet(), vs, lec, ven, grp);
                if (s == null) r.unplaced.add(c.code + " (" + block + "h)");
                else { usedDays.add(s.day); r.sessions.add(s); }
                remaining -= block;
            }
        }
        return r;
    }

    static boolean[][] slots(Map<String, boolean[][]> m, String key) {
        return m.computeIfAbsent(key, k -> new boolean[DAYS.length][PERIODS.length]);
    }

    static boolean free(boolean[][] g, int day, int start, int len) {
        for (int p = start; p < start + len; p++) if (g[day][p]) return false;
        return true;
    }

    static int load(boolean[] day) {
        int n = 0;
        for (boolean b : day) if (b) n++;
        return n;
    }

    static void mark(boolean[][] g, int day, int start, int len) {
        for (int p = start; p < start + len; p++) g[day][p] = true;
    }

    static Session place(Course c, int len, Set<Integer> avoid, List<Venue> venues,
                         Map<String, boolean[][]> lec, Map<String, boolean[][]> ven,
                         Map<String, boolean[][]> grp) {
        boolean[][] L = slots(lec, c.lecturer), G = slots(grp, c.group);
        // Try the least busy days first (for this class group and lecturer) so the week is balanced.
        Integer[] dayOrder = new Integer[DAYS.length];
        for (int d = 0; d < DAYS.length; d++) dayOrder[d] = d;
        Arrays.sort(dayOrder, Comparator.comparingInt((Integer d) -> load(G[d]) * 2 + load(L[d])));
        for (int d : dayOrder) {
            if (avoid.contains(d)) continue;
            for (int st = 0; st + len <= PERIODS.length; st++) {
                if (!free(L, d, st, len) || !free(G, d, st, len)) continue;
                for (Venue v : venues) {
                    if (v.capacity < c.students) continue;
                    boolean[][] V = slots(ven, v.name);
                    if (!free(V, d, st, len)) continue;
                    mark(L, d, st, len); mark(G, d, st, len); mark(V, d, st, len);
                    return new Session(c, v, d, st, len);
                }
            }
        }
        return null;
    }

    // ================= Views (grids of text) =================
    static LinkedHashMap<String, String[][]> buildViews(Result r, List<Course> courses,
                                                        List<String> lecturers, List<Venue> venues) {
        LinkedHashMap<String, String[][]> out = new LinkedHashMap<>();
        TreeSet<String> groups = new TreeSet<>();
        for (Course c : courses) groups.add(c.group);
        LinkedHashSet<String> lects = new LinkedHashSet<>(lecturers);
        for (Course c : courses) lects.add(c.lecturer);

        for (String g : groups) out.put("Class: " + g, grid(r.sessions, s -> s.course.group.equals(g), 0));
        for (String l : lects) out.put("Lecturer: " + l, grid(r.sessions, s -> s.course.lecturer.equals(l), 1));
        for (Venue v : venues) out.put("Venue: " + v.name, grid(r.sessions, s -> s.venue.name.equals(v.name), 2));
        return out;
    }

    static String[][] grid(List<Session> all, Predicate<Session> keep, int mode) {
        String[][] cell = new String[PERIODS.length][DAYS.length];
        for (Session s : all) {
            if (!keep.test(s)) continue;
            for (int p = s.start; p < s.start + s.length; p++) cell[p][s.day] = label(s, mode);
        }
        return cell;
    }

    static String label(Session s, int mode) {
        switch (mode) {
            case 0:  return s.course.code + "\n" + s.venue.name + "\n" + s.course.lecturer;
            case 1:  return s.course.code + "\n" + s.venue.name + "\n" + s.course.group;
            default: return s.course.code + "\n" + s.course.lecturer + "\n" + s.course.group;
        }
    }

    // ================= Excel (.xlsx) writer, no libraries =================
    static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    static final String NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";

    static void writeXlsx(File f, Header h, Map<String, String[][]> views) throws IOException {
        List<String> titles = new ArrayList<>(views.keySet());
        List<String> sheetNames = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String t : titles) {
            String n = t.replaceAll("[\\[\\]:*?/\\\\]", "");
            if (n.length() > 31) n = n.substring(0, 31);
            String base = n; int k = 2;
            while (!seen.add(n.toLowerCase())) {
                String suffix = " " + (k++);
                n = base.substring(0, Math.min(base.length(), 31 - suffix.length())) + suffix;
            }
            sheetNames.add(n);
        }
        int count = titles.size();

        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            StringBuilder ct = new StringBuilder(XML);
            ct.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
              .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
              .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
              .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
              .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
            for (int i = 1; i <= count; i++)
                ct.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                  .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
            ct.append("</Types>");
            zip(z, "[Content_Types].xml", ct.toString());

            zip(z, "_rels/.rels", XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");

            StringBuilder wb = new StringBuilder(XML);
            wb.append("<workbook xmlns=\"").append(NS).append("\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
            StringBuilder rels = new StringBuilder(XML);
            rels.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
            for (int i = 1; i <= count; i++) {
                wb.append("<sheet name=\"").append(esc(sheetNames.get(i - 1))).append("\" sheetId=\"").append(i)
                  .append("\" r:id=\"rId").append(i).append("\"/>");
                rels.append("<Relationship Id=\"rId").append(i)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i).append(".xml\"/>");
            }
            wb.append("</sheets></workbook>");
            rels.append("<Relationship Id=\"rId").append(count + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
            zip(z, "xl/workbook.xml", wb.toString());
            zip(z, "xl/_rels/workbook.xml.rels", rels.toString());
            zip(z, "xl/styles.xml", stylesXml());

            int i = 1;
            for (Map.Entry<String, String[][]> e : views.entrySet())
                zip(z, "xl/worksheets/sheet" + (i++) + ".xml", sheetXml(h, e.getKey(), e.getValue()));
        }
    }

    static String stylesXml() {
        String al = "<alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/>";
        return XML + "<styleSheet xmlns=\"" + NS + "\">"
            + "<fonts count=\"3\"><font><sz val=\"10\"/><name val=\"Arial\"/></font>"
            + "<font><b/><sz val=\"10\"/><name val=\"Arial\"/></font>"
            + "<font><b/><sz val=\"14\"/><name val=\"Arial\"/></font></fonts>"
            + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>"
            + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFD9E1F2\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>"
            + "<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border>"
            + "<border><left style=\"thin\"><color auto=\"1\"/></left><right style=\"thin\"><color auto=\"1\"/></right>"
            + "<top style=\"thin\"><color auto=\"1\"/></top><bottom style=\"thin\"><color auto=\"1\"/></bottom><diagonal/></border></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"5\">"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\">" + al + "</xf>"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\">" + al + "</xf>"
            + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\">" + al + "</xf>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\">" + al + "</xf>"
            + "</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";
    }

    static String sheetXml(Header h, String title, String[][] cell) {
        StringBuilder sb = new StringBuilder(XML);
        sb.append("<worksheet xmlns=\"").append(NS).append("\"><sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>")
          .append("<cols><col min=\"1\" max=\"1\" width=\"14\" customWidth=\"1\"/><col min=\"2\" max=\"6\" width=\"26\" customWidth=\"1\"/></cols><sheetData>");
        String[] head = {h.university, h.department, h.semester + "  |  " + title};
        for (int i = 0; i < 3; i++) {
            sb.append("<row r=\"").append(i + 1).append("\" ht=\"22\" customHeight=\"1\">");
            xcell(sb, "A" + (i + 1), head[i], 3);
            sb.append("</row>");
        }
        sb.append("<row r=\"5\" ht=\"22\" customHeight=\"1\">");
        xcell(sb, "A5", "TIME", 1);
        for (int d = 0; d < DAYS.length; d++) xcell(sb, (char) ('B' + d) + "5", DAYS[d], 1);
        sb.append("</row>");
        for (int p = 0; p < PERIODS.length; p++) {
            int row = 6 + p;
            sb.append("<row r=\"").append(row).append("\" ht=\"54\" customHeight=\"1\">");
            xcell(sb, "A" + row, PERIODS[p], 4);
            for (int d = 0; d < DAYS.length; d++) xcell(sb, (char) ('B' + d) + "" + row, cell[p][d], 2);
            sb.append("</row>");
        }
        sb.append("</sheetData><mergeCells count=\"3\"><mergeCell ref=\"A1:F1\"/><mergeCell ref=\"A2:F2\"/><mergeCell ref=\"A3:F3\"/></mergeCells>")
          .append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>")
          .append("<pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"1\"/></worksheet>");
        return sb.toString();
    }

    static void xcell(StringBuilder sb, String ref, String text, int style) {
        sb.append("<c r=\"").append(ref).append("\" s=\"").append(style).append("\"");
        if (text == null || text.isEmpty()) { sb.append("/>"); return; }
        sb.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(esc(text)).append("</t></is></c>");
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') b.append("&amp;");
            else if (c == '<') b.append("&lt;");
            else if (c == '>') b.append("&gt;");
            else if (c == '"') b.append("&quot;");
            else if (c < 32 && c != '\n') b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }

    static void zip(ZipOutputStream z, String name, String content) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    // ================= PDF writer, no libraries =================
    static void writePdf(File f, Header h, Map<String, String[][]> views) throws IOException {
        int n = views.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> off = new ArrayList<>();
        put(out, "%PDF-1.4\n");
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(5 + 2 * i).append(" 0 R ");
        obj(out, off, 1, "<< /Type /Catalog /Pages 2 0 R >>");
        obj(out, off, 2, "<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>");
        obj(out, off, 3, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
        obj(out, off, 4, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>");
        int i = 0;
        for (Map.Entry<String, String[][]> e : views.entrySet()) {
            String content = pageContent(h, e.getKey(), e.getValue(), i + 1, n);
            obj(out, off, 5 + 2 * i, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 842 595] "
                + "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents " + (6 + 2 * i) + " 0 R >>");
            obj(out, off, 6 + 2 * i, "<< /Length " + content.length() + " >>\nstream\n" + content + "endstream");
            i++;
        }
        int xref = out.size();
        int size = 5 + 2 * n;
        put(out, "xref\n0 " + size + "\n0000000000 65535 f \n");
        for (int o : off) put(out, String.format(Locale.US, "%010d 00000 n \n", o));
        put(out, "trailer\n<< /Size " + size + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        try (FileOutputStream fos = new FileOutputStream(f)) { fos.write(out.toByteArray()); }
    }

    static void put(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        out.write(b, 0, b.length);
    }

    static void obj(ByteArrayOutputStream out, List<Integer> off, int num, String body) {
        off.add(out.size());
        put(out, num + " 0 obj\n" + body + "\nendobj\n");
    }

    static String pageContent(Header h, String title, String[][] cell, int page, int pages) {
        final double W = 842, m = 28, timeW = 78, top = 492, bottom = 40, headH = 22;
        double dayW = (W - 2 * m - timeW) / DAYS.length;
        double rowH = (top - bottom - headH) / PERIODS.length;
        StringBuilder sb = new StringBuilder("0.6 w\n");

        center(sb, "F2", 15, W, 560, h.university);
        center(sb, "F2", 11, W, 543, h.department);
        center(sb, "F1", 10, W, 528, h.semester);
        center(sb, "F2", 11, W, 508, title);

        for (int c = 0; c <= DAYS.length; c++) {
            double x = c == 0 ? m : m + timeW + (c - 1) * dayW, w = c == 0 ? timeW : dayW;
            sb.append("0.85 0.88 0.95 rg\n");
            rect(sb, x, top - headH, w, headH, true);
            sb.append("0 g\n");
            rect(sb, x, top - headH, w, headH, false);
            txt(sb, "F2", 9, x + 4, top - headH + 7, c == 0 ? "TIME" : DAYS[c - 1]);
        }
        for (int r = 0; r < PERIODS.length; r++) {
            double yTop = top - headH - r * rowH;
            rect(sb, m, yTop - rowH, timeW, rowH, false);
            txt(sb, "F2", 8, m + 4, yTop - rowH / 2 - 3, PERIODS[r]);
            for (int d = 0; d < DAYS.length; d++) {
                double x = m + timeW + d * dayW;
                rect(sb, x, yTop - rowH, dayW, rowH, false);
                String t = cell[r][d];
                if (t == null) continue;
                String[] lines = t.split("\n");
                int maxChars = (int) ((dayW - 8) / 4.2);
                for (int k = 0; k < lines.length; k++) {
                    String ln = lines[k].length() > maxChars ? lines[k].substring(0, maxChars) : lines[k];
                    txt(sb, k == 0 ? "F2" : "F1", 8, x + 4, yTop - 12 - k * 11, ln);
                }
            }
        }
        txt(sb, "F1", 7, m, 22, "Generated by the Timetable System");
        txt(sb, "F1", 7, W - m - 40, 22, "Page " + page + " of " + pages);
        return sb.toString();
    }

    static void center(StringBuilder sb, String font, double size, double pageW, double y, String s) {
        double x = Math.max(10, (pageW - 0.56 * size * s.length()) / 2);
        txt(sb, font, size, x, y, s);
    }

    static void txt(StringBuilder sb, String font, double size, double x, double y, String s) {
        sb.append(String.format(Locale.US, "BT /%s %.1f Tf %.2f %.2f Td (%s) Tj ET\n", font, size, x, y, pdfEsc(s)));
    }

    static void rect(StringBuilder sb, double x, double y, double w, double h, boolean fill) {
        sb.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f re %s\n", x, y, w, h, fill ? "f" : "S"));
    }

    static String pdfEsc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 32) c = ' ';
            else if (c > 255) c = '?';
            if (c == '(' || c == ')' || c == '\\') b.append('\\');
            b.append(c);
        }
        return b.toString();
    }

    // ================= Sample data =================
    static List<String> sampleLecturers() {
        return Arrays.asList("Dr. Adeyemi", "Prof. Okafor", "Dr. Bello", "Mrs. Eze");
    }

    static List<Venue> sampleVenues() {
        return Arrays.asList(new Venue("LT 1", 300), new Venue("LT 2", 150), new Venue("Room A101", 60),
                             new Venue("Room A102", 40), new Venue("Computer Lab", 50));
    }

    static List<Course> sampleCourses() {
        return Arrays.asList(
            new Course("CSC 301", "Data Structures", "Dr. Adeyemi", "CSC 300L", 55, 3),
            new Course("CSC 303", "Operating Systems", "Prof. Okafor", "CSC 300L", 55, 3),
            new Course("CSC 305", "Database Systems", "Dr. Bello", "CSC 300L", 55, 3),
            new Course("CSC 307", "Programming Lab", "Dr. Adeyemi", "CSC 300L", 45, 2),
            new Course("MTH 301", "Numerical Methods", "Mrs. Eze", "CSC 300L", 55, 2),
            new Course("CSC 401", "Software Engineering", "Prof. Okafor", "CSC 400L", 40, 3),
            new Course("CSC 403", "Computer Networks", "Dr. Bello", "CSC 400L", 40, 3),
            new Course("GST 101", "Use of English", "Mrs. Eze", "GST 100L", 280, 2),
            new Course("GST 103", "Philosophy and Logic", "Mrs. Eze", "GST 100L", 280, 2));
    }

    // ================= GUI =================
    static class App extends JFrame {
        final DefaultTableModel lecM = new DefaultTableModel(new String[]{"Lecturer name"}, 0);
        final DefaultTableModel venM = new DefaultTableModel(new String[]{"Venue", "Capacity"}, 0);
        final DefaultTableModel couM = new DefaultTableModel(
            new String[]{"Course code", "Title", "Lecturer", "Student group", "Students", "Hours/week"}, 0);
        final JComboBox<String> lecCombo = new JComboBox<>();

        final JTextField uniF = new JTextField("BABCOCK UNIVERSITY", 20);
        final JTextField deptF = new JTextField("DEPARTMENT OF COMPUTER SCIENCE", 24);
        final JTextField semF = new JTextField("FIRST SEMESTER LECTURE TIMETABLE 2026/2027", 28);

        final JComboBox<String> viewType = new JComboBox<>(new String[]{"Class", "Lecturer", "Venue"});
        final JComboBox<String> viewItem = new JComboBox<>();
        final DefaultTableModel ttM;
        final JLabel status = new JLabel(" ");
        boolean updating = false;
        Result result;
        LinkedHashMap<String, String[][]> views;

        App() {
            super("Course - Venue - Lecturer Timetable System");
            String[] cols = new String[DAYS.length + 1];
            cols[0] = "TIME";
            System.arraycopy(DAYS, 0, cols, 1, DAYS.length);
            ttM = new DefaultTableModel(cols, 0) {
                @Override public boolean isCellEditable(int r, int c) { return false; }
            };
            lecM.addTableModelListener(e -> refreshLecCombo());

            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("1. Lecturers", lecturersTab());
            tabs.addTab("2. Venues", venuesTab());
            tabs.addTab("3. Courses", coursesTab());
            tabs.addTab("4. Timetable", timetableTab());
            add(tabs);
            setDefaultCloseOperation(EXIT_ON_CLOSE);
            setSize(1150, 660);
            setLocationRelativeTo(null);
        }

        // ---------- helpers ----------
        JPanel wrap(JTable t, JPanel form) {
            JPanel p = new JPanel(new BorderLayout(6, 6));
            p.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            p.add(form, BorderLayout.NORTH);
            p.add(new JScrollPane(t), BorderLayout.CENTER);
            return p;
        }

        JPanel row() { return new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4)); }

        void removeSelected(JTable t, DefaultTableModel m) {
            if (t.isEditing()) t.getCellEditor().stopCellEditing();
            int[] rows = t.getSelectedRows();
            for (int i = rows.length - 1; i >= 0; i--) m.removeRow(rows[i]);
        }

        void error(String msg) {
            JOptionPane.showMessageDialog(this, msg, "Check your input", JOptionPane.WARNING_MESSAGE);
        }

        String cellStr(DefaultTableModel m, int r, int c) {
            Object v = m.getValueAt(r, c);
            return v == null ? "" : v.toString().trim();
        }

        int cellInt(DefaultTableModel m, int r, int c, String what) {
            try { return Integer.parseInt(cellStr(m, r, c)); }
            catch (NumberFormatException e) {
                throw new IllegalArgumentException("Row " + (r + 1) + ": '" + what + "' must be a whole number.");
            }
        }

        void refreshLecCombo() {
            Object sel = lecCombo.getSelectedItem();
            lecCombo.removeAllItems();
            for (int i = 0; i < lecM.getRowCount(); i++) lecCombo.addItem(cellStr(lecM, i, 0));
            if (sel != null) lecCombo.setSelectedItem(sel);
        }

        // ---------- tabs ----------
        JPanel lecturersTab() {
            JTable t = new JTable(lecM);
            JTextField name = new JTextField(20);
            JButton add = new JButton("Add lecturer"), rm = new JButton("Remove selected");
            add.addActionListener(e -> {
                String n = name.getText().trim();
                if (n.isEmpty()) { error("Enter the lecturer's name."); return; }
                lecM.addRow(new Object[]{n});
                name.setText("");
            });
            rm.addActionListener(e -> removeSelected(t, lecM));
            JPanel f = row();
            f.add(new JLabel("Name:")); f.add(name); f.add(add); f.add(rm);
            return wrap(t, f);
        }

        JPanel venuesTab() {
            JTable t = new JTable(venM);
            JTextField name = new JTextField(14), cap = new JTextField(5);
            JButton add = new JButton("Add venue"), rm = new JButton("Remove selected");
            add.addActionListener(e -> {
                String n = name.getText().trim();
                int c;
                try { c = Integer.parseInt(cap.getText().trim()); }
                catch (NumberFormatException ex) { error("Capacity must be a whole number."); return; }
                if (n.isEmpty() || c <= 0) { error("Enter a venue name and a capacity above 0."); return; }
                venM.addRow(new Object[]{n, c});
                name.setText(""); cap.setText("");
            });
            rm.addActionListener(e -> removeSelected(t, venM));
            JPanel f = row();
            f.add(new JLabel("Venue:")); f.add(name); f.add(new JLabel("Capacity:")); f.add(cap); f.add(add); f.add(rm);
            return wrap(t, f);
        }

        JPanel coursesTab() {
            JTable t = new JTable(couM);
            JTextField code = new JTextField(7), title = new JTextField(14), group = new JTextField(8),
                       students = new JTextField(4), hours = new JTextField(3);
            JButton add = new JButton("Add course"), rm = new JButton("Remove selected"),
                    sample = new JButton("Load sample data"), clear = new JButton("Clear all");
            add.addActionListener(e -> {
                if (lecCombo.getSelectedItem() == null) { error("Add a lecturer first (tab 1)."); return; }
                int s, h;
                try { s = Integer.parseInt(students.getText().trim()); h = Integer.parseInt(hours.getText().trim()); }
                catch (NumberFormatException ex) { error("Students and hours must be whole numbers."); return; }
                if (code.getText().trim().isEmpty() || group.getText().trim().isEmpty() || s <= 0 || h <= 0) {
                    error("Fill in the course code, student group, students and hours."); return;
                }
                couM.addRow(new Object[]{code.getText().trim(), title.getText().trim(), lecCombo.getSelectedItem(),
                                         group.getText().trim(), s, h});
                code.setText(""); title.setText(""); students.setText(""); hours.setText("");
            });
            rm.addActionListener(e -> removeSelected(t, couM));
            sample.addActionListener(e -> loadSample());
            clear.addActionListener(e -> { lecM.setRowCount(0); venM.setRowCount(0); couM.setRowCount(0); });

            JPanel f = new JPanel(new GridLayout(2, 1));
            JPanel r1 = row(), r2 = row();
            r1.add(new JLabel("Code:")); r1.add(code); r1.add(new JLabel("Title:")); r1.add(title);
            r1.add(new JLabel("Lecturer:")); r1.add(lecCombo);
            r2.add(new JLabel("Student group:")); r2.add(group); r2.add(new JLabel("Students:")); r2.add(students);
            r2.add(new JLabel("Hours/week:")); r2.add(hours); r2.add(add); r2.add(rm); r2.add(sample); r2.add(clear);
            f.add(r1); f.add(r2);
            return wrap(t, f);
        }

        JPanel timetableTab() {
            JTable t = new JTable(ttM);
            t.setRowHeight(54);
            t.setDefaultRenderer(Object.class, new MultiLine());
            t.getColumnModel().getColumn(0).setPreferredWidth(90);
            t.getTableHeader().setReorderingAllowed(false);

            JButton gen = new JButton("Generate timetable");
            JButton xl = new JButton("Export to Excel (.xlsx)"), pdf = new JButton("Export to PDF");
            gen.addActionListener(e -> onGenerate());
            xl.addActionListener(e -> onExport(false));
            pdf.addActionListener(e -> onExport(true));
            viewType.addActionListener(e -> { if (!updating) refreshItems(); });
            viewItem.addActionListener(e -> { if (!updating) showSelected(); });

            JPanel head = new JPanel(new GridLayout(2, 1));
            JPanel r1 = row(), r2 = row();
            r1.add(new JLabel("University:")); r1.add(uniF); r1.add(new JLabel("Department:")); r1.add(deptF);
            r1.add(new JLabel("Title:")); r1.add(semF);
            r2.add(gen); r2.add(new JLabel("  View by:")); r2.add(viewType); r2.add(viewItem);
            r2.add(new JLabel("   ")); r2.add(xl); r2.add(pdf);
            head.add(r1); head.add(r2);

            JPanel p = new JPanel(new BorderLayout(6, 6));
            p.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            p.add(head, BorderLayout.NORTH);
            p.add(new JScrollPane(t), BorderLayout.CENTER);
            p.add(status, BorderLayout.SOUTH);
            return p;
        }

        // ---------- actions ----------
        void loadSample() {
            lecM.setRowCount(0); venM.setRowCount(0); couM.setRowCount(0);
            for (String l : sampleLecturers()) lecM.addRow(new Object[]{l});
            for (Venue v : sampleVenues()) venM.addRow(new Object[]{v.name, v.capacity});
            for (Course c : sampleCourses())
                couM.addRow(new Object[]{c.code, c.title, c.lecturer, c.group, c.students, c.hours});
        }

        void onGenerate() {
            try {
                if (couM.getRowCount() == 0) throw new IllegalArgumentException("Add at least one course (tab 3).");
                if (venM.getRowCount() == 0) throw new IllegalArgumentException("Add at least one venue (tab 2).");
                List<String> lecturers = new ArrayList<>();
                for (int i = 0; i < lecM.getRowCount(); i++) lecturers.add(cellStr(lecM, i, 0));
                List<Venue> venues = new ArrayList<>();
                for (int i = 0; i < venM.getRowCount(); i++)
                    venues.add(new Venue(cellStr(venM, i, 0), cellInt(venM, i, 1, "Capacity")));
                List<Course> courses = new ArrayList<>();
                for (int i = 0; i < couM.getRowCount(); i++)
                    courses.add(new Course(cellStr(couM, i, 0), cellStr(couM, i, 1), cellStr(couM, i, 2),
                        cellStr(couM, i, 3), cellInt(couM, i, 4, "Students"), cellInt(couM, i, 5, "Hours/week")));

                result = schedule(courses, venues);
                views = buildViews(result, courses, lecturers, venues);
                refreshItems();
                if (result.unplaced.isEmpty()) {
                    status.setForeground(new Color(0, 110, 0));
                    status.setText("Done. " + result.sessions.size() + " class sessions placed with no clashes.");
                } else {
                    status.setForeground(Color.RED);
                    status.setText("Could not place: " + String.join(", ", result.unplaced)
                        + "  (add venues, split the class group, or reduce hours)");
                }
            } catch (IllegalArgumentException ex) {
                error(ex.getMessage());
            }
        }

        void refreshItems() {
            if (views == null) return;
            String prefix = viewType.getSelectedItem() + ": ";
            updating = true;
            viewItem.removeAllItems();
            for (String k : views.keySet()) if (k.startsWith(prefix)) viewItem.addItem(k.substring(prefix.length()));
            updating = false;
            showSelected();
        }

        void showSelected() {
            ttM.setRowCount(0);
            if (views == null || viewItem.getSelectedItem() == null) return;
            String[][] g = views.get(viewType.getSelectedItem() + ": " + viewItem.getSelectedItem());
            if (g == null) return;
            for (int p = 0; p < PERIODS.length; p++) {
                Object[] row = new Object[DAYS.length + 1];
                row[0] = PERIODS[p];
                for (int d = 0; d < DAYS.length; d++) row[d + 1] = g[p][d];
                ttM.addRow(row);
            }
        }

        void onExport(boolean pdf) {
            if (views == null || views.isEmpty()) { error("Click \"Generate timetable\" first."); return; }
            JFileChooser fc = new JFileChooser();
            fc.setSelectedFile(new File(pdf ? "timetable.pdf" : "timetable.xlsx"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            File f = fc.getSelectedFile();
            String ext = pdf ? ".pdf" : ".xlsx";
            if (!f.getName().toLowerCase().endsWith(ext)) f = new File(f.getPath() + ext);
            Header h = new Header(uniF.getText().trim(), deptF.getText().trim(), semF.getText().trim());
            try {
                if (pdf) writePdf(f, h, views); else writeXlsx(f, h, views);
                JOptionPane.showMessageDialog(this, "Saved " + views.size() + " timetables to:\n" + f.getAbsolutePath());
            } catch (IOException ex) {
                error("Could not save the file: " + ex.getMessage());
            }
        }
    }

    /** Shows multi-line text in timetable cells and colours booked slots. */
    static class MultiLine extends JTextArea implements TableCellRenderer {
        final Font plain = new Font("SansSerif", Font.PLAIN, 11), bold = new Font("SansSerif", Font.BOLD, 11);
        MultiLine() {
            setLineWrap(true); setWrapStyleWord(true); setOpaque(true);
            setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        }
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            String s = v == null ? "" : v.toString();
            setText(s);
            setFont(c == 0 ? bold : plain);
            setBackground(c == 0 ? new Color(0xD9E1F2) : s.isEmpty() ? Color.WHITE : new Color(0xE2F0D9));
            setForeground(Color.BLACK);
            return this;
        }
    }

    // ================= Entry point =================
    static void demo() throws IOException {
        List<Course> cs = sampleCourses();
        List<Venue> vs = sampleVenues();
        Result r = schedule(cs, vs);
        LinkedHashMap<String, String[][]> v = buildViews(r, cs, sampleLecturers(), vs);
        Header h = new Header("BABCOCK UNIVERSITY", "DEPARTMENT OF COMPUTER SCIENCE", "FIRST SEMESTER LECTURE TIMETABLE 2026/2027");
        writeXlsx(new File("demo_timetable.xlsx"), h, v);
        writePdf(new File("demo_timetable.pdf"), h, v);
        System.out.println("Sessions placed: " + r.sessions.size() + ", unplaced: " + r.unplaced);
        System.out.println("Views exported: " + v.size() + " -> demo_timetable.xlsx, demo_timetable.pdf");
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--demo")) { demo(); return; }
        try {
            for (UIManager.LookAndFeelInfo i : UIManager.getInstalledLookAndFeels())
                if ("Nimbus".equals(i.getName())) { UIManager.setLookAndFeel(i.getClassName()); break; }
        } catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new App().setVisible(true));
    }
}
