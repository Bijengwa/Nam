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
        public Period last;
        public boolean inPeriod;
        public int next = Integer.MIN_VALUE, late, cycleDay;
        public boolean hasData() { return last != null; }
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
        if (r.last != null) {
            r.cycleDay = t - r.last.start + 1;
            r.next = r.last.start + r.avgCycle;
            if (!r.inPeriod && r.next <= t) r.late = t - r.next;
            // Estimates: ovulation about 14 days before the next period.
            for (int k = 1; k <= 6; k++) {
                int s = r.last.start + r.avgCycle * k;
                int o = s - 14;
                for (int i = -5; i <= 1; i++) if (o + i > t) r.fertile.add(o + i);
                if (o > t) r.ovulation.add(o);
                for (int i = 0; i < r.avgPeriod; i++) {
                    int x = s + i;
                    if (x > t || (!r.inPeriod && k == 1 && r.next <= t && x >= t)) r.predicted.add(x);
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
        Period first = r.periods.get(0);
        if (inWindow(first.start, day)) return true; // the cycle before the first logged period
        for (Period p : r.periods) {
            if (p.cycle >= 15 && p.cycle <= 60 && inWindow(p.start + p.cycle, day)) return true;
        }
        for (int k = 1; k <= 6; k++) if (inWindow(r.last.start + r.avgCycle * k, day)) return true;
        return false;
    }

    /** nextStart: the (real or estimated) first day of the period that ends the cycle. */
    private static boolean inWindow(int nextStart, int day) {
        int o = nextStart - 14;
        return day >= o - 5 && day <= o + 1;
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
