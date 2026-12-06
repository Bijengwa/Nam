package com.example.nam;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeSet;

/**
 * Pure cycle maths. A day is an int: days since 1 Jan 1970 (no time zone problems).
 */
public final class CycleLogic {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final long DAY_MS = 86_400_000L;

    private CycleLogic() {}

    // ---------- dates ----------
    public static int today() {
        Calendar c = Calendar.getInstance();
        return dayOf(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
    }

    /** month0 is 0 = January. */
    public static int dayOf(int year, int month0, int dayOfMonth) {
        Calendar c = new GregorianCalendar(UTC);
        c.clear();
        c.set(year, month0, dayOfMonth);
        return (int) Math.floorDiv(c.getTimeInMillis(), DAY_MS);
    }

    public static Calendar cal(int day) {
        Calendar c = new GregorianCalendar(UTC);
        c.setTimeInMillis(day * DAY_MS);
        return c;
    }

    private static String fmt(int day, String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.ENGLISH);
        f.setTimeZone(UTC);
        return f.format(cal(day).getTime());
    }

    /** "7 Jan", "7–13 Jan" or "28 Dec – 3 Jan". */
    public static String niceRange(int a, int b) {
        if (b <= a) return nice(a);
        Calendar x = cal(a), y = cal(b);
        if (x.get(Calendar.MONTH) == y.get(Calendar.MONTH) && x.get(Calendar.YEAR) == y.get(Calendar.YEAR)) {
            return x.get(Calendar.DAY_OF_MONTH) + "\u2013" + nice(b);
        }
        return nice(a) + " \u2013 " + nice(b);
    }

    public static String iso(int day) { return fmt(day, "yyyy-MM-dd"); }
    public static String nice(int day) { return fmt(day, "d MMM"); }
    public static String niceYear(int day) { return fmt(day, "d MMM yyyy"); }
    public static String weekdayYear(int day) { return fmt(day, "EEE, d MMM yyyy"); }
    public static String longDay(int day) { return fmt(day, "EEEE, d MMMM"); }
    public static String monthTitle(int day) { return fmt(day, "MMMM yyyy"); }

    /** Parse "YYYY-MM-DD"; returns Integer.MIN_VALUE if bad. */
    public static int parseIso(String s) {
        if (s == null || !s.matches("\\d{4}-\\d\\d-\\d\\d")) return Integer.MIN_VALUE;
        String[] p = s.split("-");
        return dayOf(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
    }

    // ---------- model ----------
    public static final class Period {
        public int start, end, len, cycle; // cycle = days to the next start, 0 if none
        public boolean open;
    }

    public static final class Result {
        public final List<Period> periods = new ArrayList<>();
        public final List<Integer> cycles = new ArrayList<>();
        public final Set<Integer> all = new HashSet<>();
        public final Set<Integer> predicted = new HashSet<>();
        public final Set<Integer> fertile = new HashSet<>();
        public final Set<Integer> ovulation = new HashSet<>();
        public int avgCycle, avgPeriod, doneCount;
        /**
         * The cycle length used to predict the next period: the EARLIEST of the median of her last 6 cycles and
         * the average of her last 3 (recent cycles count more, and early errs toward protection). cycleLate is
         * the latest plausible one (the largest of median of 6, average of 3 and average of 6).
         */
        public int cycleEst, cycleLate;
        /** Latest plausible start of the next period (next is the earliest). */
        public int nextLate = Integer.MIN_VALUE;
        public Period last;
        public boolean inPeriod;
        public int next = Integer.MIN_VALUE, late, cycleDay;
        public boolean hasData() { return last != null; }

        // ---- day-by-day risk (see Kind) ----
        /** The day the data was calculated for. */
        public int today;
        /** Her shortest and longest recent cycle (outliers left out) and how many cycles that used. */
        public int shortest, longest, cyclesUsed;
        /** The period was expected on or before today and has not started. */
        public boolean overdue;

        /**
         * What a day is: a logged period day, an expected period day, ovulation (estimate), a danger day,
         * a caution day or a safe day. Works for ANY day, past or future. NONE = more than one cycle
         * before the first logged period (nothing is known).
         *
         * How it is worked out (a day is judged inside its own cycle):
         *  - Past cycle (between two logged periods): the real next start places ovulation.
         *  - Current and future cycles: the next start is predicted from her average cycle, again and again,
         *    so there is no end date and a newly logged period moves everything.
         *  - Ovulation = 14 days before the next period starts.
         *  - DANGER = ovulation minus 5 days up to ovulation plus 1 day (sperm survive up to 5 days).
         *  - CAUTION = the calendar-rhythm band (cycle day shortest-18 up to longest-11, from her recent
         *    cycles) plus 2 days either side of the danger days. This covers her cycles being irregular.
         *  - SAFE = everything else. Safe means lower risk, never zero.
         *  - If the period is late: the days since it was due count as CAUTION, and it is expected from today.
         */
        public Kind kindOf(int day) {
            if (all.contains(day)) return Kind.PERIOD;
            if (periods.isEmpty()) return Kind.NONE;
            Period f = periods.get(0);
            if (day < f.start) {
                if (day < f.start - cycleEst) return Kind.NONE;
                return risk(day, f.start - cycleEst, f.start, f.start);
            }
            if (day < last.start) {
                Period p = f;
                for (Period q : periods) if (q.start <= day) p = q;
                int len = p.cycle;
                int nextStart = len >= 15 && len <= 60 ? p.start + len : p.start + cycleEst;
                return risk(day, p.start, nextStart, nextStart);
            }
            // a period that is still going on: the days it usually still lasts are expected period days
            if (last.open && day > today && day < last.start + avgPeriod) return Kind.EXPECTED;
            int width = cycleLate - cycleEst;
            int a1 = overdue ? today : next;
            if (day < a1) {
                if (overdue && day >= next) return Kind.CAUTION;
                return risk(day, last.start, next, nextLate);
            }
            int anchor = a1 + Math.floorDiv(day - a1, cycleEst) * cycleEst;
            // the period may start anywhere from the earliest to the latest plausible day
            if (day - anchor < width + avgPeriod) return Kind.EXPECTED;
            return risk(day, anchor, anchor + cycleEst, anchor + cycleLate);
        }

        /**
         * nextEarly / nextLate: the earliest and latest plausible first day of the period that ends this cycle.
         * The danger window must cover ovulation for BOTH, so it is one window from (earliest ovulation - 5)
         * to (latest ovulation + 1). Ovulation itself is shown from the earliest to the latest day.
         */
        private Kind risk(int day, int anchor, int nextEarly, int nextLateStart) {
            int oe = nextEarly - 14, ol = nextLateStart - 14;
            if (day >= oe && day <= ol) return Kind.OVULATION;
            if (day >= oe - 5 && day <= ol + 1) return Kind.DANGER;
            boolean rhythm = day >= anchor + shortest - 19 && day <= anchor + longest - 12;
            boolean margin = day >= oe - 7 && day <= ol + 3;
            return rhythm || margin ? Kind.CAUTION : Kind.SAFE;
        }

        public Level levelOf(int day) { return level(kindOf(day)); }

        /** First and last day of the run of days with the same level as {@code day}. */
        public int[] runAt(int day) {
            Level lv = levelOf(day);
            int a = day, b = day;
            for (int i = 0; i < 500 && levelOf(a - 1) == lv; i++) a--;
            for (int i = 0; i < 500 && levelOf(b + 1) == lv; i++) b++;
            return new int[]{a, b};
        }

        /** The next run of the level that starts after {@code after} (skipping a run that is going on). Null if none within ~15 months. */
        public int[] nextRun(int after, Level lv) {
            int d = after;
            while (d < after + 500 && levelOf(d) == lv) d++;
            for (; d < after + 500; d++) {
                if (levelOf(d) == lv) {
                    int e = d;
                    while (e < after + 900 && levelOf(e + 1) == lv) e++;
                    return new int[]{d, e};
                }
            }
            return null;
        }

        /** Which day of its phase (period, danger days, caution, safe days) a day is, and how long the phase lasts. Null when unknown. */
        public Phase phaseOf(int day) {
            Level lv = levelOf(day);
            if (lv == Level.NONE) return null;
            int[] run = runAt(day);
            return new Phase(lv, day - run[0] + 1, run[1] - run[0] + 1);
        }

        /** First day of the expected period that starts the n-th coming cycle (n = 1 is the next one). */
        public int upcomingStart(int n) {
            int a1 = overdue ? today : next;
            return a1 + (n - 1) * cycleEst;
        }
    }

    /** Day {@code n} of a phase that lasts {@code total} days. */
    public static final class Phase {
        public final Level level;
        public final int n, total;
        Phase(Level level, int n, int total) { this.level = level; this.n = n; this.total = total; }
        public int left() { return total - n; }
        public String label() {
            switch (level) {
                case PERIOD: return "period";
                case DANGER: return "danger days";
                case CAUTION: return "caution";
                default: return "safe days";
            }
        }
        /** "Day 2 of danger days (5 left)". */
        public String text() {
            return "Day " + n + " of " + label() + (left() > 0 ? " (" + left() + " left)" : " (last day)");
        }
    }

    public enum Kind { NONE, PERIOD, EXPECTED, OVULATION, DANGER, CAUTION, SAFE }

    /** The four things a person needs to tell apart. */
    public enum Level { NONE, PERIOD, DANGER, CAUTION, SAFE }

    public static Level level(Kind k) {
        switch (k) {
            case PERIOD: case EXPECTED: return Level.PERIOD;
            case OVULATION: case DANGER: return Level.DANGER;
            case CAUTION: return Level.CAUTION;
            case SAFE: return Level.SAFE;
            default: return Level.NONE;
        }
    }

    /** Recent cycles (up to 12) without obvious outliers (more than 10 days from the middle one). */
    static List<Integer> usableCycles(List<Integer> cycles) {
        List<Integer> recent = new ArrayList<>(cycles.subList(Math.max(0, cycles.size() - 12), cycles.size()));
        if (recent.size() < 4) return recent;
        List<Integer> sorted = new ArrayList<>(recent);
        Collections.sort(sorted);
        double med = sorted.size() % 2 == 1 ? sorted.get(sorted.size() / 2)
                : (sorted.get(sorted.size() / 2 - 1) + sorted.get(sorted.size() / 2)) / 2.0;
        List<Integer> keep = new ArrayList<>();
        for (int c : recent) if (Math.abs(c - med) <= 10) keep.add(c);
        return keep;
    }

    /** All period days, with an open period running to today. */
    public static TreeSet<Integer> allDays(AppData d, int t) {
        TreeSet<Integer> set = new TreeSet<>(d.days);
        if (d.open != AppData.NONE) for (int x = d.open; x <= t; x++) set.add(x);
        return set;
    }

    public static Result calc(AppData d, int t) {
        Result r = new Result();
        TreeSet<Integer> days = allDays(d, t);
        r.all.addAll(days);
        Period cur = null;
        for (int x : days) {
            if (cur != null && x - cur.end == 1) {
                cur.end = x;
            } else {
                cur = new Period();
                cur.start = cur.end = x;
                r.periods.add(cur);
            }
        }
        for (Period p : r.periods) {
            p.len = p.end - p.start + 1;
            p.open = d.open != AppData.NONE && d.open >= p.start && d.open <= p.end;
        }
        for (int i = 1; i < r.periods.size(); i++) {
            int c = r.periods.get(i).start - r.periods.get(i - 1).start;
            r.periods.get(i - 1).cycle = c;
            if (c >= 15 && c <= 60) r.cycles.add(c);
        }
        List<Integer> doneLens = new ArrayList<>();
        for (Period p : r.periods) if (!p.open) doneLens.add(p.len);
        r.doneCount = doneLens.size();
        r.avgCycle = r.cycles.isEmpty() ? d.cyc : meanLast(r.cycles, 6);
        r.avgPeriod = doneLens.isEmpty() ? d.per : meanLast(doneLens, 6);
        r.last = r.periods.isEmpty() ? null : r.periods.get(r.periods.size() - 1);
        r.inPeriod = days.contains(t);
        r.today = t;
        estimateCycle(r, d.cyc);
        List<Integer> used = usableCycles(r.cycles);
        r.cyclesUsed = used.size();
        r.shortest = used.isEmpty() ? r.avgCycle : Collections.min(used);
        r.longest = used.isEmpty() ? r.avgCycle : Collections.max(used);
        // with fewer than 3 cycles we know little: assume at least 4 days of give either way
        if (used.size() < 3) { r.shortest = Math.min(r.shortest, r.avgCycle - 4); r.longest = Math.max(r.longest, r.avgCycle + 4); }
        if (r.last != null) {
            r.cycleDay = t - r.last.start + 1;
            r.next = r.last.start + r.cycleEst;
            r.nextLate = r.last.start + r.cycleLate;
            // late = past even the latest plausible start
            r.overdue = !r.inPeriod && t > r.nextLate;
            if (r.overdue) r.late = t - r.next;
            // Estimates: ovulation about 14 days before the next period.
            for (int k = 1; k <= 6; k++) {
                int s = r.last.start + r.cycleEst * k;
                int o = s - 14;
                for (int i = -5; i <= 1; i++) if (o + i > t) r.fertile.add(o + i);
                if (o > t) r.ovulation.add(o);
                for (int i = 0; i < r.avgPeriod; i++) {
                    int x = s + i;
                    if (x > t || (r.overdue && k == 1 && x >= t)) r.predicted.add(x);
                }
            }
        }
        return r;
    }

    /**
     * True when the day falls in the estimated fertile window (5 days before to 1 day after the
     * estimated ovulation, which is 14 days before the next period). Unlike Result.fertile this
     * also answers for days that are already past. Period days never count.
     */
    public static boolean inFertileWindow(Result r, int day) {
        if (r.periods.isEmpty() || r.all.contains(day)) return false;
        return r.levelOf(day) == Level.DANGER;
    }

    /**
     * Predicts the cycle length. Early = the earliest of (median of the last 6 cycles, average of the last 3),
     * rounded down. Late = the largest of (median of 6, average of 3, average of 6), rounded. With no cycles yet
     * both are her usual length.
     */
    static void estimateCycle(Result r, int usual) {
        List<Integer> c = r.cycles;
        if (c.isEmpty()) { r.cycleEst = r.cycleLate = usual; return; }
        List<Integer> last6 = new ArrayList<>(c.subList(Math.max(0, c.size() - 6), c.size()));
        List<Integer> sorted = new ArrayList<>(last6);
        Collections.sort(sorted);
        int n = sorted.size();
        double median = n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        double avg3 = mean(c.subList(Math.max(0, c.size() - 3), c.size()));
        double avg6 = mean(last6);
        r.cycleEst = (int) Math.floor(Math.min(median, avg3) + 1e-9);
        r.cycleLate = Math.max(r.cycleEst, (int) Math.round(Math.max(median, Math.max(avg3, avg6))));
    }

    private static double mean(List<Integer> a) {
        double sum = 0;
        for (int v : a) sum += v;
        return sum / a.size();
    }

    private static int meanLast(List<Integer> a, int n) {
        List<Integer> s = a.subList(Math.max(0, a.size() - n), a.size());
        double sum = 0;
        for (int v : s) sum += v;
        return (int) Math.round(sum / s.size());
    }

    public static int min(List<Integer> a) { return Collections.min(a); }
    public static int max(List<Integer> a) { return Collections.max(a); }

    // ---------- actions ----------
    /** "Started" or "ended" pressed for a day. Returns an error message, or null when done. */
    public static String startOrEnd(AppData d, int day, int t) {
        if (day > t) return "Please pick today or an earlier day.";
        if (d.open != AppData.NONE) {
            if (day < d.open) return "The end day must be on or after the start day (" + nice(d.open) + ").";
            for (int x = d.open; x <= day; x++) d.days.add(x);
            d.open = AppData.NONE;
        } else {
            d.days.add(day);
            d.open = day;
        }
        return null;
    }

    /** Add a whole past period (first to last day, both included). Returns an error message, or null when done. */
    public static String addPeriod(AppData d, int start, int end, int t) {
        if (end < start) return "The last day must be on or after the first day.";
        if (end > t) return "Periods can be added only up to today.";
        if (end - start > 20) return "That is more than 3 weeks. Please check the dates.";
        for (int x = start; x <= end; x++) d.days.add(x);
        return null;
    }

    /** Turn one day on or off as a period day. */
    public static void toggleDay(AppData d, int day, int t) {
        if (allDays(d, t).contains(day)) {
            if (d.open != AppData.NONE && day >= d.open) {
                for (int x = d.open; x < day; x++) d.days.add(x);
                d.open = AppData.NONE;
            }
            d.days.remove(day);
            DayLog l = d.logs.get(day);
            if (l != null) { l.flow = null; d.cleanLog(day); }
        } else {
            d.days.add(day);
        }
    }

    public static void deletePeriod(AppData d, Period p) {
        for (int x = p.start; x <= p.end; x++) d.days.remove(x);
        if (d.open != AppData.NONE && d.open >= p.start && d.open <= p.end) d.open = AppData.NONE;
    }
}
