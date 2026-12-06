package com.example.nam;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.ColorRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDragHandleView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final String[] FLOW = DayLog.FLOW;
    private static final String[] SYM = DayLog.SYM;
    private static final String[] SLEEP = DayLog.SLEEP;
    private static final String[] ALCOHOL = DayLog.ALCOHOL;
    private static final String[] EXERCISE = DayLog.EXERCISE;
    private static final String[] MOOD = DayLog.MOOD;

    private AppData data;
    private FrameLayout content;
    private BottomNavigationView nav;
    private int tab = R.id.nav_today;
    private int lastTab = 0;
    private int pickDay;           // day chosen for "started/ended"
    private int logDay;            // day shown on the Log tab
    private int histTab;           // History section: 0 periods, 1 daily logs, 2 Intimacy
    private int monthFirst;        // 1st of the month shown in Calendar
    private int selected = AppData.NONE;
    private String flash;          // short message under the main button
    private byte[] exportBytes;    // file content waiting for the "save as" screen
    private final ActivityResultLauncher<String> saveZip =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"), this::writeExport);
    private final ActivityResultLauncher<String> saveCsv =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("text/csv"), this::writeExport);
    private final ActivityResultLauncher<String[]> openPeriodsCsv =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importPeriods);
    private Runnable notifyRefresh; // redraws the notifications sheet after the permission answer
    private String pendingFlag;    // reminder switch waiting for the notification permission
    private final ActivityResultLauncher<String> askNotify =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), ok -> {
                String key = pendingFlag;
                pendingFlag = null;
                if (key == null) return;
                if (ok) {
                    Store.setFlag(this, Reminders.key(key, Store.space(this)), true);
                    Reminders.schedule(this);
                } else {
                    Toast.makeText(this, "Notifications are blocked. Allow them for this app in the phone settings.", Toast.LENGTH_LONG).show();
                }
                if (this.notifyRefresh != null) this.notifyRefresh.run();
                render();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        if (!Store.unlocked) { goLock(); return; }
        Store.protectScreen(this);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false); // no picture of the app in Recents
        setContentView(R.layout.activity_main);
        View root = findViewById(R.id.mainRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(b.left, b.top, b.right, 0);
            return insets;
        });
        data = Store.data(this);
        Reminders.schedule(this);
        content = findViewById(R.id.content);
        nav = findViewById(R.id.nav);
        nav.setItemActiveIndicatorEnabled(false);
        int t = CycleLogic.today();
        pickDay = t;
        logDay = t;
        monthFirst = firstOfMonth(t);
        if (savedInstanceState != null) tab = savedInstanceState.getInt("tab", R.id.nav_today);
        nav.setSelectedItemId(tab);
        nav.setOnItemSelectedListener(item -> { tab = item.getItemId(); render(); return true; });
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab); // the same tab comes back after rotation or a theme change
    }

    @Override
    protected void onStart() {
        super.onStart();
        Store.screenStarted();
        if (isFinishing()) return;
        if (!Store.unlocked) { goLock(); return; } // the app was left: the word is asked again, every time
        // shared data: follow the partner list and redraw when the partner's phone changes something
        Sync.onRemoteChange = () -> { data = Store.data(this); render(); };
        Cloud.watch(this);
        Sync.reconcile(this);
        data = Store.data(this);
        if (content != null) render(); // the day may have changed
    }

    @Override
    protected void onStop() {
        super.onStop();
        Sync.onRemoteChange = null;
        Store.screenStopped(this);
    }

    private void goLock() {
        startActivity(new Intent(this, LockActivity.class));
        finish();
    }

    private void changed() {
        Store.save(this);
        render();
    }

    private void render() {
        if (content == null) return;
        int t = CycleLogic.today();
        if (pickDay > t) pickDay = t;
        if (logDay > t) logDay = t;
        CycleLogic.Result r = CycleLogic.calc(data, t);
        // keep the scroll position when the same tab is redrawn
        int keepY = 0;
        if (content.getChildCount() > 0 && content.getChildAt(0) instanceof ScrollView && lastTab == tab) {
            keepY = content.getChildAt(0).getScrollY();
        }
        content.removeAllViews();
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setFillViewport(true);
        LinearLayout col = column();
        col.setPadding(dp(Ui.SIDE), 0, dp(Ui.SIDE), dp(Ui.GAP * 5));
        sv.addView(col);
        if (tab == R.id.nav_calendar) calendarTab(col, r, t);
        else if (tab == R.id.nav_log) logTab(col, r, t);
        else if (tab == R.id.nav_history) historyTab(col, r, t);
        else if (tab == R.id.nav_more) moreTab(col, r, t);
        else todayTab(col, r, t);
        content.addView(sv);
        if (lastTab != tab) {
            // soft cross-fade between tabs
            sv.setAlpha(0f);
            sv.setTranslationY(dp(6));
            sv.animate().alpha(1f).translationY(0).setDuration(180).start();
        } else if (keepY > 0) {
            int y = keepY;
            sv.post(() -> sv.scrollTo(0, y));
        }
        lastTab = tab;
    }

    // =================== Today ===================
    private void todayTab(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(Ui.eyebrow(this, CycleLogic.longDay(t)));
        col.addView(Ui.largeTitle(this, w("Her cycle")));
        partnerSwitch(col);
        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(Ui.SIDE), dp(Ui.GAP * 3), dp(Ui.SIDE), dp(Ui.SIDE));
        col.addView(card);

        String top, big, sub, status;
        boolean warn = false;
        if (!r.hasData()) {
            top = "Welcome"; big = "Start"; sub = w("Mark her period");
            status = w("Press \"Her period started\" when it begins. Add past periods on the Calendar tab.");
        } else if (r.inPeriod) {
            CycleLogic.Phase ph = r.phaseOf(t);
            top = "Period"; big = "Day " + (ph == null ? t - r.last.start + 1 : ph.n);
            sub = (ph != null && ph.left() > 0 ? ph.left() + " left \u00b7 " : "") + "Cycle day " + r.cycleDay;
            status = data.open != AppData.NONE ? w("Her period is on. Press \"Her period ended\" when it stops.") : "Today is marked as a period day.";
        } else if (r.late > 0) {
            top = "Cycle day"; big = String.valueOf(r.cycleDay); sub = r.late + (r.late == 1 ? " day late" : " days late");
            status = w("Her period was expected on ") + CycleLogic.nice(r.next) + ". Cycles often move by a few days.";
            warn = true;
        } else {
            int n = r.next - t;
            CycleLogic.Phase ph = r.phaseOf(t);
            if (ph != null && ph.level != CycleLogic.Level.PERIOD) {
                top = ph.level == CycleLogic.Level.DANGER ? "Danger days" : ph.level == CycleLogic.Level.CAUTION ? "Caution" : "Safe days";
                big = "Day " + ph.n;
                sub = (ph.left() > 0 ? ph.left() + " left" : "last day") + " \u00b7 Cycle day " + r.cycleDay;
            } else {
                top = "Cycle day"; big = String.valueOf(r.cycleDay);
                sub = n > 0 ? "Next period in " + n + (n == 1 ? " day" : " days") : "Period expected any day";
            }
            status = (n > 0 ? "Next period likely " : "Period expected by ") + (n > 0 ? CycleLogic.niceRange(r.next, r.nextLate) : CycleLogic.nice(r.nextLate))
                    + (CycleLogic.inFertileWindow(r, t) ? ". Today may be a fertile day." : ".");
        }

        FrameLayout ringBox = new FrameLayout(this);
        RingView ring = new RingView(this);
        ring.setResult(r);
        ringBox.addView(ring, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        LinearLayout mid = column();
        mid.setGravity(Gravity.CENTER);
        mid.addView(center(Ui.text(this, top, 15, R.color.mute, Ui.REGULAR)));
        mid.addView(center(Ui.text(this, big, 44, R.color.ink, Ui.BOLD)));
        mid.addView(center(Ui.text(this, sub, 15, warn ? R.color.berry : R.color.mute, Ui.REGULAR)));
        ringBox.addView(mid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        card.addView(ringBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView st = center(Ui.text(this, status, 15, warn ? R.color.berry : R.color.mute, Ui.REGULAR));
        card.addView(st, lp(Ui.GAP, Ui.GAP * 2, Ui.GAP, Ui.GAP * 2));

        String dayWord = pickDay == t ? "today" : pickDay == t - 1 ? "yesterday" : "on " + CycleLogic.nice(pickDay);
        MaterialButton main = Ui.filled(this, (data.open != AppData.NONE ? w("Her period ended ") : w("Her period started ")) + dayWord);
        main.setOnClickListener(v -> {
            String err = CycleLogic.startOrEnd(data, pickDay, CycleLogic.today());
            if (err != null) { flash = err; render(); return; }
            boolean ended = data.open == AppData.NONE;
            flash = (ended ? "Saved: period ended on " : "Saved: period started on ") + CycleLogic.nice(pickDay) + ".";
            pickDay = CycleLogic.today();
            changed();
        });
        card.addView(main, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        String label = pickDay == t ? "today" : pickDay == t - 1 ? "yesterday" : CycleLogic.niceYear(pickDay);
        MaterialButton when = Ui.plain(this, pickDay == t ? "Not today? Pick another day  ⌄" : "On " + label + " · change  ⌄", R.color.berry);
        when.setContentDescription("Change the day: " + label);
        when.setOnClickListener(v -> pickDate());
        card.addView(when, lp(0, Ui.GAP / 2, 0, 0));
        if (flash != null) {
            card.addView(center(Ui.text(this, flash, 14, R.color.mute, Ui.REGULAR)), lp(0, 0, 0, Ui.GAP));
            flash = null;
        }

        riskToday(col, r, t);
    }

    // =================== Log ===================
    /** Entering things: the daily check-in for a chosen day, and Intimacy entries. */
    private void logTab(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(Ui.eyebrow(this, CycleLogic.longDay(t)));
        col.addView(Ui.largeTitle(this, "Log"));
        partnerSwitch(col);

        col.addView(Ui.header(this, "Daily check-in"));
        LinearLayout dg = Ui.group(this);
        String dayLabel = logDay == t ? "Today" : logDay == t - 1 ? "Yesterday" : CycleLogic.weekdayYear(logDay);
        LinearLayout dayRow = Ui.row(this, "Day", dayLabel, true);
        dayRow.setContentDescription("Day to log: " + dayLabel + ". Tap to choose another day.");
        Ui.tappable(dayRow, v -> {
            Calendar c = CycleLogic.cal(logDay);
            DatePickerDialog d = new DatePickerDialog(this, (dv, y, m, dd) -> { logDay = CycleLogic.dayOf(y, m, dd); render(); },
                    c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
            d.getDatePicker().setMaxDate(System.currentTimeMillis());
            d.show();
        });
        Ui.add(dg, dayRow);
        col.addView(dg);
        boolean isP = CycleLogic.allDays(data, t).contains(logDay);
        checkIn(col, logDay, isP);
        col.addView(Ui.footer(this, isP ? "Flow shows on period days. Everything saves as you tap."
                : "Flow shows on period days (start a period on Today, or mark the day on the Calendar). Everything saves as you tap."));

        intimacySection(col, r, t);
    }

    /** Today's risk, the next danger days, the next period, how long it is safe, and the next three cycles. */
    private void riskToday(LinearLayout col, CycleLogic.Result r, int t) {
        if (!r.hasData()) return;
        CycleLogic.Kind k = r.kindOf(t);
        String head;
        switch (k) {
            case PERIOD: head = "Today: Period"; break;
            case EXPECTED: head = r.overdue ? "Today: Period is late" : "Today: Period expected"; break;
            case OVULATION: head = "Today: Ovulation, highest risk"; break;
            case DANGER: head = "Today: Danger day"; break;
            case CAUTION: head = r.overdue ? "Today: Caution, period is late" : "Today: Caution"; break;
            case SAFE: head = "Today: Safe"; break;
            default: return;
        }
        int[] kc = kindColors(k);
        LinearLayout card = Ui.card(this);
        card.setBackground(Ui.rounded(this, kc[0], Ui.RADIUS + 4));
        card.addView(Ui.text(this, head, 20, kc[1], Ui.BOLD));
        CycleLogic.Phase phNow = r.phaseOf(t);
        if (phNow != null && !r.overdue) card.addView(Ui.text(this, phNow.text(), 15, kc[1], Ui.MEDIUM), lp(0, Ui.GAP / 2, 0, 0));
        String why;
        switch (k) {
            case OVULATION: case DANGER: why = w("This is in her fertile window. Pregnancy is most likely on these days."); break;
            case CAUTION: why = r.overdue ? w("Her period has not come yet, so her dates are uncertain. Treat the days as risky.")
                    : w("Her cycles are not the same length every month, so she could still be fertile."); break;
            case SAFE: why = "Lower risk, never zero. Estimated from her logged cycles."; break;
            case EXPECTED: why = w("Her period should start about now, so the danger window is behind us."); break;
            default: why = w("Her period is on.");
        }
        card.addView(Ui.text(this, why, 14, kc[1], Ui.REGULAR), lp(0, Ui.GAP / 2, 0, 0));
        col.addView(card, lp(0, Ui.GAP * 2, 0, Ui.GAP * 2));

        LinearLayout g = Ui.group(this);
        CycleLogic.Level now = CycleLogic.level(k);
        if (now == CycleLogic.Level.DANGER) {
            Ui.add(g, Ui.row(this, "Danger days now", "until " + CycleLogic.nice(r.runAt(t)[1]), false));
        }
        int[] nd = r.nextRun(t, CycleLogic.Level.DANGER);
        Ui.add(g, Ui.row(this, "Next danger days", nd == null ? "–" : CycleLogic.niceRange(nd[0], nd[1]), false));
        Ui.add(g, Ui.row(this, w("Next period"), r.overdue ? "late, any day" : "likely " + CycleLogic.niceRange(r.next, r.nextLate), false));
        if (now == CycleLogic.Level.SAFE) {
            Ui.add(g, Ui.row(this, "Safe until", CycleLogic.nice(r.runAt(t)[1]), false));
        } else {
            int[] ns = r.nextRun(t, CycleLogic.Level.SAFE);
            Ui.add(g, Ui.row(this, "Next safe days", ns == null ? "–" : CycleLogic.niceRange(ns[0], ns[1]), false));
        }
        LinearLayout more = Ui.row(this, w("Coming up and her numbers"), null, true);
        more.setContentDescription(w("Coming up and her numbers: the next three cycles and her averages"));
        Ui.tappable(more, v -> cycleSheet());
        Ui.add(g, more);
        col.addView(g);
        col.addView(Ui.footer(this, "Estimates from her logged cycles. Safe is lower risk, never zero."));
    }

    /** The detail Today leaves out: her averages and the next three cycles, day by day. */
    private void cycleSheet() {
        int t = CycleLogic.today();
        CycleLogic.Result r = CycleLogic.calc(data, t);
        LinearLayout[] holder = new LinearLayout[1];
        BottomSheetDialog sheet = sheet(holder);
        LinearLayout col = holder[0];
        col.addView(Ui.text(this, w("Her cycle in numbers"), 24, R.color.ink, Ui.BOLD), lp(4, 0, 0, Ui.GAP));
        col.addView(Ui.header(this, w("Her numbers")));
        String[][] items = {
                {r.avgCycle + " days", "Average cycle" + (r.cycles.isEmpty() ? " (default)" : "")},
                {r.avgPeriod + " days", "Average period" + (r.doneCount == 0 ? " (default)" : "")},
                {r.hasData() ? (r.late > 0 ? r.late + " days late" : CycleLogic.niceRange(r.next, r.nextLate)) : "–", "Next period (likely)"},
                {r.cycles.isEmpty() ? "–" : CycleLogic.min(r.cycles) + "–" + CycleLogic.max(r.cycles) + " days", "Shortest to longest cycle"}};
        for (int i = 0; i < 4; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.addView(stat(items[i]), weight(0, 0, Ui.GAP / 2, Ui.GAP));
            row.addView(stat(items[i + 1]), weight(Ui.GAP / 2, 0, 0, Ui.GAP));
            col.addView(row);
        }
        col.addView(Ui.footer(this, r.periods.isEmpty() ? w("Log a few periods and her averages will show here.")
                : "Based on " + r.periods.size() + " logged period" + (r.periods.size() > 1 ? "s" : "")
                + w(". Averages use her last 6 cycles. Predictions get better as you log more.")));
        col.addView(Ui.footer(this, w("Estimates from her logged cycles, which range from ") + r.shortest + " to " + r.longest
                + " days. Danger = fertile window. Caution = extra days because her cycles vary. Safe is lower risk, never zero."));

        col.addView(Ui.header(this, "Coming up"));
        for (int n = 1; n <= 3; n++) {
            int a = r.upcomingStart(n), b = a + r.cycleEst - 1;
            col.addView(Ui.text(this, w("Her cycle ") + n + " \u00b7 " + CycleLogic.nice(a) + " to " + CycleLogic.nice(b), 13, R.color.mute, Ui.MEDIUM),
                    lp(Ui.SIDE, 0, 0, Ui.GAP / 2));
            LinearLayout cg = Ui.group(this);
            int s = a;
            CycleLogic.Level cur = r.levelOf(a);
            for (int d = a + 1; d <= b + 1; d++) {
                CycleLogic.Level l = d <= b ? r.levelOf(d) : null;
                if (l != cur) {
                    Ui.add(cg, runRow(cur, s, d - 1));
                    cur = l;
                    s = d;
                }
            }
            col.addView(cg, lp(0, 0, 0, Ui.GAP * 2));
        }
        MaterialButton done = Ui.filled(this, "Done");
        done.setOnClickListener(v -> sheet.dismiss());
        col.addView(done, weightless(0, Ui.GAP * 2, 0, 0, dp(52)));
        sheet.show();
    }

    /** A row of the Coming up list: coloured dot, what it is, and its dates. */
    private View runRow(CycleLogic.Level l, int a, int b) {
        String label;
        int dot;
        switch (l) {
            case PERIOD: label = w("Her period (expected)"); dot = R.color.berry; break;
            case DANGER: label = "Danger days"; dot = R.color.danger; break;
            case CAUTION: label = "Caution"; dot = R.color.caution_ink; break;
            default: label = "Safe"; dot = R.color.safe_ink; break;
        }
        LinearLayout row = Ui.row(this, label, CycleLogic.niceRange(a, b), false);
        TextView t = (TextView) row.getChildAt(0);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setSize(dp(12), dp(12));
        d.setColor(color(dot));
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        t.setCompoundDrawablePadding(dp(Ui.GAP + 2));
        row.setMinimumHeight(dp(Ui.ROW_MIN));
        return row;
    }

    private View stat(String[] s) {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, s[0], 22, R.color.ink, Ui.BOLD));
        c.addView(Ui.text(this, s[1], 13, R.color.mute, Ui.REGULAR), lp(0, Ui.GAP / 2, 0, 0));
        return c;
    }

    /** Pick the first and last day of a past period on one calendar; fills all the days in between. */
    private void addPastPeriod() {
        int t = CycleLogic.today();
        com.google.android.material.datepicker.CalendarConstraints limits = new com.google.android.material.datepicker.CalendarConstraints.Builder()
                .setEnd(t * 86_400_000L)
                .setValidator(com.google.android.material.datepicker.DateValidatorPointBackward.before(t * 86_400_000L + 86_399_999L))
                .build();
        com.google.android.material.datepicker.MaterialDatePicker<androidx.core.util.Pair<Long, Long>> picker =
                com.google.android.material.datepicker.MaterialDatePicker.Builder.dateRangePicker()
                        .setTitleText("First and last day of her period")
                        .setCalendarConstraints(limits)
                        .setSelection(new androidx.core.util.Pair<>((t - 4) * 86_400_000L, t * 86_400_000L))
                        .build();
        picker.addOnPositiveButtonClickListener(sel -> {
            if (sel == null || sel.first == null || sel.second == null) return;
            int a = (int) Math.floorDiv(sel.first, 86_400_000L), b = (int) Math.floorDiv(sel.second, 86_400_000L);
            String err = CycleLogic.addPeriod(data, a, b, CycleLogic.today());
            if (err != null) { Toast.makeText(this, err, Toast.LENGTH_LONG).show(); return; }
            flash = "Saved: period from " + CycleLogic.nice(a) + " to " + CycleLogic.nice(b) + ".";
            Toast.makeText(this, flash, Toast.LENGTH_SHORT).show();
            changed();
        });
        picker.show(getSupportFragmentManager(), "pastPeriod");
    }

    private void pickDate() {
        Calendar c = CycleLogic.cal(pickDay);
        DatePickerDialog d = new DatePickerDialog(this, (v, y, m, dd) -> { pickDay = CycleLogic.dayOf(y, m, dd); render(); },
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        d.getDatePicker().setMaxDate(System.currentTimeMillis());
        d.show();
    }

    // =================== Calendar ===================
    private void calendarTab(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(Ui.eyebrow(this, CycleLogic.monthTitle(t).equals(CycleLogic.monthTitle(monthFirst)) ? "This month" : "Calendar"));
        col.addView(Ui.largeTitle(this, CycleLogic.monthTitle(monthFirst)));
        partnerSwitch(col);
        LinearLayout card = Ui.card(this);
        card.setPadding(dp(Ui.GAP), dp(Ui.GAP), dp(Ui.GAP), dp(Ui.SIDE));
        col.addView(card);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        MaterialButton prev = Ui.plain(this, "‹  Previous", R.color.berry), next = Ui.plain(this, "Next  ›", R.color.berry);
        prev.setContentDescription("Previous month");
        next.setContentDescription("Next month");
        prev.setOnClickListener(v -> { monthFirst = firstOfMonth(monthFirst - 1); render(); });
        next.setOnClickListener(v -> { monthFirst = firstOfMonth(monthFirst + 32); render(); });
        head.addView(prev);
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (monthFirst != firstOfMonth(t)) {
            MaterialButton back = Ui.plain(this, "Today", R.color.berry);
            back.setOnClickListener(v -> { monthFirst = firstOfMonth(CycleLogic.today()); render(); });
            head.addView(back);
            head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
        head.addView(next);
        card.addView(head, lp(0, 0, 0, Ui.GAP));

        MonthView mv = new MonthView(this);
        mv.show(monthFirst, r, data.logs, data.nightCounts(), t, selected);
        mv.setOnDay(day -> { selected = day; render(); openDay(day); });
        card.addView(mv);

        col.addView(Ui.header(this, "Key"));
        LinearLayout key = Ui.card(this);
        ChipGroup flow = new ChipGroup(this);
        flow.setChipSpacingHorizontal(dp(Ui.SIDE));
        flow.setChipSpacingVertical(dp(Ui.GAP));
        flow.addView(legend("Period", R.color.berry, 0));
        flow.addView(legend("Expected period", 0, R.color.berry));
        flow.addView(legend("Danger day", R.color.danger_bg, R.color.danger_ink));
        flow.addView(legend("Ovulation (estimate)", R.color.danger, 0));
        flow.addView(legend("Caution", R.color.caution_bg, R.color.caution_ink));
        flow.addView(legend("Safe (lower risk)", R.color.safe_bg, R.color.safe_ink));
        TextView heart = Ui.text(this, "♥  Intimacy", 14, R.color.ink, Ui.REGULAR);
        heart.setMinHeight(dp(24));
        heart.setGravity(Gravity.CENTER_VERTICAL);
        flow.addView(heart);
        key.addView(flow);
        col.addView(key);
        col.addView(Ui.footer(this, w("Every day is coloured from her logged cycles and is an estimate. Safe means lower risk, never zero. "
                + "Caution covers her cycles not being the same length every month. Tap a day to mark it as a period day, log flow, how she feels and her habits, or add an Intimacy entry.")));
    }

    /** What a day is, in words, for the day sheet and the Today screen. */
    static String kindText(CycleLogic.Kind k) {
        switch (k) {
            case PERIOD: return "Period";
            case EXPECTED: return "Period expected (estimate)";
            case OVULATION: return "Ovulation (estimate): highest risk";
            case DANGER: return "Danger day: fertile window";
            case CAUTION: return "Caution: could still be fertile";
            case SAFE: return "Safe: lower risk, not zero";
            default: return "";
        }
    }

    /** {background, text} colours of a kind. */
    static int[] kindColors(CycleLogic.Kind k) {
        switch (k) {
            case PERIOD: return new int[]{R.color.berry, R.color.white};
            case EXPECTED: return new int[]{R.color.blush, R.color.berry};
            case OVULATION: return new int[]{R.color.danger, R.color.white};
            case DANGER: return new int[]{R.color.danger_bg, R.color.danger_ink};
            case CAUTION: return new int[]{R.color.caution_bg, R.color.caution_ink};
            default: return new int[]{R.color.safe_bg, R.color.safe_ink};
        }
    }

    /** One legend item: a small circle (filled and/or outlined) and its label. */
    private View legend(String label, @ColorRes int fill, @ColorRes int stroke) {
        TextView t = Ui.text(this, label, 14, R.color.ink, Ui.REGULAR);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setSize(dp(14), dp(14));
        d.setColor(fill == 0 ? 0 : color(fill));
        if (stroke != 0) d.setStroke(dp(2), color(stroke));
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        t.setCompoundDrawablePadding(dp(Ui.GAP));
        t.setMinHeight(dp(24));
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    // =================== sheets ===================
    /** A bottom sheet with a drag handle, rounded top corners and a scrolling column. */
    private BottomSheetDialog sheet(LinearLayout[] colOut) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout outer = column();
        outer.addView(new BottomSheetDragHandleView(this));
        ScrollView sv = new ScrollView(this);
        LinearLayout col = column();
        col.setPadding(dp(Ui.SIDE), 0, dp(Ui.SIDE), dp(Ui.GAP * 4));
        sv.addView(col);
        outer.addView(sv);
        sheet.setContentView(outer);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        colOut[0] = col;
        return sheet;
    }

    /** The day sheet: period day on/off, flow, how she feels, mood, sleep, alcohol, exercise, note, intimacy. */
    private void openDay(int day) {
        int t = CycleLogic.today();
        selected = day;
        LinearLayout[] holder = new LinearLayout[1];
        BottomSheetDialog sheet = sheet(holder);
        LinearLayout col = holder[0];

        col.addView(Ui.text(this, CycleLogic.longDay(day), 24, R.color.ink, Ui.BOLD), lp(4, 0, 0, Ui.GAP));
        CycleLogic.Kind kindNow = CycleLogic.calc(data, t).kindOf(day);
        if (kindNow != CycleLogic.Kind.NONE) {
            int[] kc = kindColors(kindNow);
            LinearLayout pillRow = new LinearLayout(this);
            pillRow.addView(Ui.pill(this, w(kindText(kindNow)), kc[0], kc[1]));
            CycleLogic.Phase phDay = CycleLogic.calc(data, t).phaseOf(day);
            col.addView(pillRow, lp(4, 0, 0, phDay == null ? Ui.GAP * 2 : Ui.GAP / 2));
            if (phDay != null) col.addView(Ui.text(this, phDay.text(), 14, R.color.mute, Ui.REGULAR), lp(4, 0, 0, Ui.GAP * 2));
        }
        DayLog cur = data.logs.get(day);
        boolean isP = CycleLogic.allDays(data, t).contains(day);
        if (day > t) {
            col.addView(Ui.footer(this, "This day is in the future. Periods can be marked only for today or earlier."));
        } else {
            MaterialButton tog = isP ? Ui.tonal(this, "Period day · tap to remove") : Ui.filled(this, "Mark as period day");
            tog.setOnClickListener(v -> {
                CycleLogic.toggleDay(data, day, CycleLogic.today());
                changed();
                sheet.dismiss();
                openDay(day);
            });
            col.addView(tog, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        }
        checkIn(col, day, isP);
        if (day <= t) {
            List<Encounter> night = data.encOnNight(day);
            col.addView(Ui.header(this, night.size() > 1 ? "Intimacy · that night " + night.size() + " times" : "Intimacy · that night"));
            LinearLayout g = Ui.group(this);
            addNight(g, night, CycleLogic.calc(data, t), e -> { sheet.dismiss(); entrySheet(e, e.day, () -> openDay(day)); });
            LinearLayout add = Ui.actionRow(this, "♥  Add entry", R.color.berry);
            Ui.tappable(add, v -> { sheet.dismiss(); entrySheet(null, day, () -> openDay(day)); });
            Ui.add(g, add);
            col.addView(g);
        }
        MaterialButton done = Ui.filled(this, "Done");
        done.setOnClickListener(v -> sheet.dismiss());
        col.addView(done, weightless(0, Ui.GAP * 3, 0, 0, dp(52)));
        if (cur != null && !cur.isEmpty()) {
            MaterialButton delLog = Ui.plain(this, "Delete this day's log", R.color.danger);
            delLog.setContentDescription("Delete what was logged for " + CycleLogic.longDay(day));
            delLog.setOnClickListener(v -> dialog()
                    .setTitle("Delete this day's log?")
                    .setMessage(CycleLogic.longDay(day) + w(": flow, how she feels, mood, habits and the note. Period days and Intimacy entries stay."))
                    .setNegativeButton("Keep", null)
                    .setPositiveButton("Delete", (d, x) -> { data.logs.remove(day); Store.save(this); sheet.dismiss(); })
                    .show());
            col.addView(delLog, lp(0, Ui.GAP, 0, 0));
        }

        sheet.setOnDismissListener(d -> render());
        sheet.show();
    }

    /**
     * The daily check-in for one day: flow (on period days), how she feels, mood, sleep, alcohol,
     * exercise and a note. Used by the day sheet and by the Log tab; every change is saved at once.
     */
    private void checkIn(LinearLayout col, int day, boolean isP) {
        DayLog cur = data.logs.get(day);
        if (isP) {
            col.addView(Ui.header(this, "Flow"));
            col.addView(chips(FLOW, cur == null ? null : Collections.singletonList(cur.flow), false, (v, on) -> {
                DayLog l = data.logFor(day);
                l.flow = on ? v : null;
                data.cleanLog(day);
                changed();
            }));
        }
        col.addView(Ui.header(this, w("How she feels")));
        col.addView(chips(SYM, cur == null ? null : new ArrayList<>(cur.symptoms), true, (v, on) -> {
            DayLog l = data.logFor(day);
            if (on) l.symptoms.add(v); else l.symptoms.remove(v);
            data.cleanLog(day);
            changed();
        }));
        col.addView(Ui.header(this, "Mood"));
        col.addView(chips(MOOD, cur == null ? null : Collections.singletonList(cur.mood), false, (v, on) -> {
            DayLog l = data.logFor(day);
            l.mood = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(Ui.header(this, "Sleep"));
        col.addView(chips(SLEEP, cur == null ? null : Collections.singletonList(cur.sleep), false, (v, on) -> {
            data.logFor(day).sleep = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(Ui.header(this, "Alcohol"));
        col.addView(chips(ALCOHOL, cur == null ? null : Collections.singletonList(cur.alcohol), false, (v, on) -> {
            data.logFor(day).alcohol = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(Ui.header(this, "Exercise"));
        col.addView(chips(EXERCISE, cur == null ? null : Collections.singletonList(cur.exercise), false, (v, on) -> {
            data.logFor(day).exercise = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(Ui.header(this, "Note"));
        EditText note = Ui.input(this, "Anything to remember", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        note.setMinLines(3);
        note.setGravity(Gravity.TOP);
        if (cur != null && cur.note != null) note.setText(cur.note);
        note.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                DayLog l = data.logFor(day);
                l.note = s.toString();
                data.cleanLog(day);
                Store.save(MainActivity.this); // no re-render while typing
            }
        });
        col.addView(note, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private interface OnChip { void on(String value, boolean checked); }

    private ChipGroup chips(String[] values, List<String> on, boolean multi, OnChip cb) {
        ChipGroup g = new ChipGroup(this);
        g.setSingleSelection(!multi);
        g.setChipSpacingHorizontal(dp(Ui.GAP));
        g.setChipSpacingVertical(dp(Ui.GAP));
        for (String v : values) {
            Chip c = new Chip(this);
            c.setText(v);
            c.setCheckable(true);
            c.setCheckedIconVisible(false);
            c.setChecked(on != null && on.contains(v));
            c.setTextSize(15);
            c.setChipMinHeight(dp(40));
            c.setEnsureMinTouchTargetSize(true);
            c.setChipCornerRadius(dp(20));
            c.setChipStrokeWidth(0);
            c.setChipBackgroundColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{color(R.color.accent_fill), color(R.color.card)}));
            c.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{color(R.color.white), color(R.color.ink)}));
            c.setRippleColor(ColorStateList.valueOf(color(R.color.field)));
            c.setOnClickListener(x -> cb.on(v, c.isChecked()));
            g.addView(c);
        }
        return g;
    }

    // =================== Intimacy ===================
    private interface OnEntry { void on(Encounter e); }

    /** Log tab: one-tap log, entries waiting for details, add with details, and the latest few entries. */
    private void intimacySection(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(Ui.header(this, "Intimacy"));
        MaterialButton now = Ui.tonal(this, "＋  Log now");
        now.setBackgroundTintList(ColorStateList.valueOf(color(R.color.blush))); // tinted: clear, but quieter than the main button
        now.setContentDescription("Log an entry now, details later");
        now.setOnClickListener(v -> quickLog());
        col.addView(now, weightless(0, 0, 0, Ui.GAP * 2, dp(52)));
        LinearLayout g = Ui.group(this);
        List<Encounter> pending = new ArrayList<>();
        for (Encounter e : data.encNewestFirst()) if (e.pending) pending.add(e);
        if (!pending.isEmpty()) {
            LinearLayout row = Ui.row(this, "Complete details", null, true);
            TextView badge = Ui.pill(this, String.valueOf(pending.size()), R.color.accent_fill, R.color.white);
            row.addView(badge, 1);
            row.setContentDescription("Complete details, " + pending.size() + " waiting");
            Ui.tappable(row, v -> pendingSheet());
            Ui.add(g, row);
        }
        // tonight: from the evening until 06:00 the next morning
        Calendar clock = Calendar.getInstance();
        int tonight = clock.get(Calendar.HOUR_OF_DAY) * 60 + clock.get(Calendar.MINUTE) < Encounter.NIGHT_ENDS ? t - 1 : t;
        List<Encounter> today = data.encOnNight(tonight);
        if (!today.isEmpty()) {
            if (today.size() > 1) Ui.add(g, Ui.row(this, "Tonight", today.size() + " times", false));
            addNight(g, today, r, e -> entrySheet(e, e.day, null));
        }
        LinearLayout add = Ui.actionRow(this, "Add with details", R.color.berry);
        Ui.tappable(add, v -> entrySheet(null, CycleLogic.today(), null));
        Ui.add(g, add);
        col.addView(g);
        // a compact list of the latest entries (not the ones already shown for tonight)
        List<Encounter> recent = new ArrayList<>();
        for (Encounter e : data.encNewestFirst()) {
            if (e.night() == tonight) continue;
            if (recent.size() == 3) break;
            recent.add(e);
        }
        if (!recent.isEmpty()) {
            col.addView(Ui.header(this, "Recent"));
            LinearLayout rg = Ui.group(this);
            addEntryList(rg, recent, r, true, e -> entrySheet(e, e.day, null));
            LinearLayout all = Ui.actionRow(this, "See all in History", R.color.berry);
            Ui.tappable(all, v -> showHistory(2));
            Ui.add(rg, all);
            col.addView(rg);
        }
        col.addView(Ui.footer(this, data.enc.isEmpty() ? "A private log of dates and times, shown against the fertile days. "
                + "\"Log now\" saves this exact time in one tap; add the details later."
                : "\"Log now\" saves this exact time in one tap. Long-press the app icon for \"Quick add\" without opening the app."));
    }

    /** One tap: an entry at this exact time, with a short "Saved" and Undo. */
    private void quickLog() {
        Encounter e = QuickLog.add(this);
        render();
        com.google.android.material.snackbar.Snackbar sb = com.google.android.material.snackbar.Snackbar
                .make(content, "Saved · " + Encounter.timeText(this, e.minute), com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                .setAction("Undo", v -> { QuickLog.undo(this, e); render(); });
        sb.setAnchorView(nav);
        sb.show();
    }

    /** The entries logged with one tap that still need their details. */
    private void pendingSheet() {
        LinearLayout[] holder = new LinearLayout[1];
        BottomSheetDialog sheet = sheet(holder);
        LinearLayout col = holder[0];
        col.addView(Ui.text(this, "Complete details", 24, R.color.ink, Ui.BOLD), lp(4, 0, 0, Ui.GAP));
        col.addView(Ui.text(this, w("Logged with one tap. Add protection, what she took, a note, or fix the time."), 15, R.color.mute, Ui.REGULAR), lp(4, 0, 0, Ui.GAP * 2));
        LinearLayout g = Ui.group(this);
        List<Encounter> pending = new ArrayList<>();
        for (Encounter e : data.encNewestFirst()) if (e.pending) pending.add(e);
        addEntryList(g, pending, CycleLogic.calc(data, CycleLogic.today()), true, e -> { sheet.dismiss(); entrySheet(e, e.day, null); });
        col.addView(g);
        sheet.show();
    }

    /** The entries of one night, labelled "1st · 10:15 PM", "2nd · 1:05 AM (after midnight)". */
    private void addNight(LinearLayout group, List<Encounter> night, CycleLogic.Result r, OnEntry cb) {
        for (int i = 0; i < night.size(); i++) {
            Encounter e = night.get(i);
            String time = Encounter.timeText(this, e.minute) + (e.afterMidnight() ? " (after midnight)" : "");
            addEntryRow(group, e, r, night.size() > 1 ? Encounter.ordinal(i + 1) + " · " + time : time, cb);
        }
    }

    /** Rows for a list of entries, added to a group. Entries in the estimated fertile window get a tag. */
    private void addEntryList(LinearLayout group, List<Encounter> list, CycleLogic.Result r, boolean withDate, OnEntry cb) {
        for (Encounter e : list) {
            String time = Encounter.timeText(this, e.minute);
            addEntryRow(group, e, r, withDate ? CycleLogic.weekdayYear(e.day) + " · " + time : time, cb);
        }
    }

    private void addEntryRow(LinearLayout group, Encounter e, CycleLogic.Result r, String title, OnEntry cb) {
        {
            boolean fert = CycleLogic.inFertileWindow(r, e.day);
            boolean risky = fert && e.prot != Encounter.PROT_YES;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(Ui.ROW_MIN + 8));
            row.setPadding(dp(Ui.SIDE), dp(Ui.GAP + 4), dp(Ui.SIDE), dp(Ui.GAP + 4));
            LinearLayout left = column();
            left.addView(Ui.text(this, title, 17, R.color.ink, Ui.REGULAR));
            List<String> bits = new ArrayList<>();
            if (e.pending) bits.add("Details pending");
            if (e.protText() != null) bits.add(e.protText());
            if (e.pullText() != null) bits.add("Pulled out: " + e.pullText());
            if (e.medLabel() != null) bits.add(w("She took: ") + e.medLabel());
            if (!bits.isEmpty()) left.addView(Ui.text(this, TextUtils.join(" · ", bits), 13, R.color.mute, Ui.REGULAR), lp(0, 2, 0, 0));
            if (e.hasNote()) {
                TextView n = Ui.text(this, e.note.trim(), 14, R.color.mute, Ui.REGULAR);
                n.setMaxLines(2);
                n.setEllipsize(TextUtils.TruncateAt.END);
                left.addView(n, lp(0, 2, 0, 0));
            }
            row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (fert) {
                TextView pill = Ui.pill(this, risky ? "Fertile · unprotected" : "Fertile window",
                        risky ? R.color.blush : R.color.lav, risky ? R.color.berry : R.color.lav_ink);
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pl.setMarginStart(dp(Ui.GAP));
                row.addView(pill, pl);
            }
            row.addView(Ui.chevron(this));
            row.setContentDescription("Entry " + title + (fert ? ", in the fertile window" : ""));
            Ui.tappable(row, v -> cb.on(e));
            Ui.add(group, row);
        }
    }

    /**
     * Add (existing == null) or edit an entry. It starts on defDay at the current time.
     * onClose runs after the sheet closes, however it closes.
     */
    private void entrySheet(Encounter existing, int defDay, Runnable onClose) {
        int t = CycleLogic.today();
        Calendar now = Calendar.getInstance();
        int[] day = {existing != null ? existing.day : Math.min(defDay, t)};
        int[] minute = {existing != null ? existing.minute : now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)};
        int[] prot = {existing != null ? existing.prot : Encounter.PROT_NONE};
        int[] pull = {existing != null ? existing.pull : Encounter.PULL_NONE};
        int[] med = {existing != null ? existing.med : Encounter.MED_NONE};

        LinearLayout[] holder = new LinearLayout[1];
        BottomSheetDialog sheet = sheet(holder);
        LinearLayout col = holder[0];
        col.addView(Ui.text(this, existing == null ? "New entry" : "Edit entry", 24, R.color.ink, Ui.BOLD), lp(4, 0, 0, Ui.GAP));

        col.addView(Ui.header(this, "When"));
        LinearLayout when = Ui.group(this);
        LinearLayout dateRow = Ui.row(this, "Date", CycleLogic.weekdayYear(day[0]), true);
        LinearLayout timeRow = Ui.row(this, "Time", Encounter.timeText(this, minute[0]), true);
        TextView dateVal = (TextView) dateRow.getChildAt(1), timeVal = (TextView) timeRow.getChildAt(1);
        Ui.tappable(dateRow, v -> {
            Calendar c = CycleLogic.cal(day[0]);
            DatePickerDialog d = new DatePickerDialog(this, (dv, y, m, dd) -> {
                day[0] = CycleLogic.dayOf(y, m, dd);
                dateVal.setText(CycleLogic.weekdayYear(day[0]));
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
            d.getDatePicker().setMaxDate(System.currentTimeMillis());
            d.show();
        });
        Ui.tappable(timeRow, v -> new TimePickerDialog(this, (tv, h, m) -> {
            minute[0] = h * 60 + m;
            timeVal.setText(Encounter.timeText(this, minute[0]));
        }, minute[0] / 60, minute[0] % 60, DateFormat.is24HourFormat(this)).show());
        Ui.add(when, dateRow);
        Ui.add(when, timeRow);
        col.addView(when);

        col.addView(Ui.header(this, "Protection"));
        col.addView(chips(new String[]{"Protected", "Unprotected"},
                existing == null || existing.prot == Encounter.PROT_NONE ? null
                        : Collections.singletonList(existing.prot == Encounter.PROT_YES ? "Protected" : "Unprotected"),
                false, (v, on) -> prot[0] = !on ? Encounter.PROT_NONE : v.equals("Protected") ? Encounter.PROT_YES : Encounter.PROT_NO));

        col.addView(Ui.header(this, "Pulled out?"));
        String[] pullNames = {"Yes", "No", "Not applicable"};
        int[] pullVals = {Encounter.PULL_YES, Encounter.PULL_NO, Encounter.PULL_NA};
        col.addView(chips(pullNames, existing == null || existing.pull == Encounter.PULL_NONE ? null
                        : Collections.singletonList(existing.pullText()),
                false, (v, on) -> {
                    pull[0] = Encounter.PULL_NONE;
                    if (on) for (int i = 0; i < pullNames.length; i++) if (pullNames[i].equals(v)) pull[0] = pullVals[i];
                }));

        col.addView(Ui.header(this, w("Did she take anything?")));
        String[] medNames = {"None", "Daily pill", "Emergency pill", "Other"};
        int[] medVals = {Encounter.MED_NOTHING, Encounter.MED_DAILY, Encounter.MED_EMERGENCY, Encounter.MED_OTHER};
        EditText medText = Ui.input(this, w("What did she take?"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        medText.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        if (existing != null && existing.medText != null) medText.setText(existing.medText);
        medText.setVisibility(med[0] == Encounter.MED_OTHER ? View.VISIBLE : View.GONE);
        String medNow = null;
        if (existing != null) for (int i = 0; i < medVals.length; i++) if (medVals[i] == existing.med) medNow = medNames[i];
        col.addView(chips(medNames, medNow == null ? null : Collections.singletonList(medNow), false, (v, on) -> {
            med[0] = Encounter.MED_NONE;
            if (on) for (int i = 0; i < medNames.length; i++) if (medNames[i].equals(v)) med[0] = medVals[i];
            medText.setVisibility(med[0] == Encounter.MED_OTHER ? View.VISIBLE : View.GONE);
        }));
        col.addView(medText, lp(0, Ui.GAP, 0, 0));

        col.addView(Ui.header(this, "Note"));
        EditText note = Ui.input(this, "Optional", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        note.setMinLines(2);
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        note.setGravity(Gravity.TOP);
        if (existing != null && existing.note != null) note.setText(existing.note);
        col.addView(note, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton save = Ui.filled(this, "Save");
        Runnable doSave = () -> {
            String n = note.getText().toString().trim();
            String medTxt = medText.getText().toString().trim();
            if (medTxt.isEmpty()) medTxt = null;
            if (existing == null) {
                Encounter ne = new Encounter(day[0], minute[0], prot[0], n.isEmpty() ? null : n);
                ne.pull = pull[0];
                ne.med = med[0];
                ne.medText = med[0] == Encounter.MED_OTHER ? medTxt : null;
                data.enc.add(ne);
            } else {
                boolean moved = existing.day != day[0] || existing.minute != minute[0];
                existing.day = day[0];
                existing.minute = minute[0];
                existing.prot = prot[0];
                existing.pull = pull[0];
                existing.med = med[0];
                existing.medText = med[0] == Encounter.MED_OTHER ? medTxt : null;
                existing.note = n.isEmpty() ? null : n;
                existing.pending = false; // details were looked at and saved
                if (moved) existing.stampZone();
            }
            data.sortEnc();
            Store.save(this);
            sheet.dismiss();
        };
        save.setOnClickListener(v -> {
            // Checks before saving: the date and time always exist (the pickers start on a real value).
            Calendar nowC = Calendar.getInstance();
            boolean future = day[0] > CycleLogic.today()
                    || (day[0] == CycleLogic.today() && minute[0] > nowC.get(Calendar.HOUR_OF_DAY) * 60 + nowC.get(Calendar.MINUTE));
            boolean twin = false;
            for (Encounter o : data.enc) if (o != existing && o.day == day[0] && o.minute == minute[0]) twin = true;
            if (!future && !twin) { doSave.run(); return; }
            dialog()
                    .setTitle(future ? "That time is in the future" : "Already logged")
                    .setMessage(future ? "This date and time have not happened yet. Save it anyway?"
                            : "There is already an entry at exactly this date and time. Save another one?")
                    .setNegativeButton("Go back", null)
                    .setPositiveButton("Save anyway", (d, x) -> doSave.run())
                    .show();
        });
        col.addView(save, weightless(0, Ui.GAP * 3, 0, 0, dp(52)));
        if (existing != null) {
            MaterialButton del = Ui.plain(this, "Delete entry", R.color.danger);
            del.setOnClickListener(v -> dialog()
                    .setTitle("Delete this entry?")
                    .setMessage(CycleLogic.weekdayYear(existing.day) + ", " + Encounter.timeText(this, existing.minute))
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (d, x) -> {
                        data.enc.remove(existing);
                        Store.save(this);
                        sheet.dismiss();
                    })
                    .show());
            col.addView(del, lp(0, Ui.GAP, 0, 0));
        }
        MaterialButton cancel = Ui.plain(this, "Cancel", R.color.berry);
        cancel.setOnClickListener(v -> sheet.dismiss());
        col.addView(cancel, lp(0, existing != null ? 0 : Ui.GAP, 0, 0));

        sheet.setOnDismissListener(d -> { render(); if (onClose != null) onClose.run(); });
        sheet.show();
    }

    // =================== History ===================
    // Filters of the History tab: kept while the app is open.
    private String histQuery = "";
    private int histRange;                     // 0 all time, 1 last 3 months, 2 this year, 3 picked dates
    private int histFrom = AppData.NONE, histTo = AppData.NONE;

    /** History: Periods, Daily logs and Intimacy, each on its own tab, newest first, with search and date filters. */
    private void historyTab(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(Ui.eyebrow(this, "Everything logged"));
        col.addView(Ui.largeTitle(this, "History"));
        partnerSwitch(col);

        com.google.android.material.tabs.TabLayout tabs = new com.google.android.material.tabs.TabLayout(this);
        tabs.setTabMode(com.google.android.material.tabs.TabLayout.MODE_FIXED);
        tabs.setTabGravity(com.google.android.material.tabs.TabLayout.GRAVITY_FILL);
        tabs.setBackground(Ui.rounded(this, R.color.card, Ui.RADIUS));
        tabs.setSelectedTabIndicatorColor(color(R.color.berry));
        tabs.setTabTextColors(color(R.color.mute), color(R.color.berry));
        tabs.setTabRippleColor(ColorStateList.valueOf(color(R.color.field)));
        tabs.setTabIndicatorFullWidth(false);
        for (String name : new String[]{"Periods", "Daily logs", "Intimacy"}) tabs.addTab(tabs.newTab().setText(name).setContentDescription(name));
        col.addView(tabs, lp(0, Ui.GAP, 0, Ui.GAP));

        EditText search = Ui.input(this, "Search", InputType.TYPE_CLASS_TEXT);
        search.setText(histQuery);
        search.setSingleLine(true);
        search.setContentDescription("Search notes and details");
        col.addView(search, lp(0, Ui.GAP / 2, 0, 0));

        ChipGroup range = chips(new String[]{"All time", "3 months", "This year", histRange == 3 && histFrom != AppData.NONE
                ? CycleLogic.niceRange(histFrom, histTo) : "Pick dates…"},
                Collections.singletonList(histRange == 0 ? "All time" : histRange == 1 ? "3 months" : histRange == 2 ? "This year"
                        : histFrom != AppData.NONE ? CycleLogic.niceRange(histFrom, histTo) : "Pick dates…"), false, (v, on) -> {
                    if (v.equals("All time")) histRange = 0;
                    else if (v.equals("3 months")) histRange = 1;
                    else if (v.equals("This year")) histRange = 2;
                    else { pickHistoryDates(); return; }
                    render();
                });
        range.setSelectionRequired(true);
        for (int i = 0; i < range.getChildCount(); i++) {
            Chip c = (Chip) range.getChildAt(i);
            c.setTextSize(13);
            c.setChipMinHeight(dp(32));
        }
        col.addView(range, lp(0, Ui.GAP, 0, 0));

        LinearLayout list = column();
        col.addView(list);
        search.setVisibility(histTab == 0 ? View.GONE : View.VISIBLE);
        fillHistory(list, r, t);
        tabs.selectTab(tabs.getTabAt(histTab));
        tabs.addOnTabSelectedListener(new com.google.android.material.tabs.TabLayout.OnTabSelectedListener() {
            public void onTabSelected(com.google.android.material.tabs.TabLayout.Tab tab) {
                histTab = tab.getPosition();
                search.setVisibility(histTab == 0 ? View.GONE : View.VISIBLE);
                fillHistory(list, CycleLogic.calc(data, CycleLogic.today()), CycleLogic.today());
            }
            public void onTabUnselected(com.google.android.material.tabs.TabLayout.Tab tab) {}
            public void onTabReselected(com.google.android.material.tabs.TabLayout.Tab tab) {}
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                histQuery = s.toString();
                fillHistory(list, CycleLogic.calc(data, CycleLogic.today()), CycleLogic.today()); // only the list: typing keeps going
            }
        });
    }

    private void pickHistoryDates() {
        int t = CycleLogic.today();
        com.google.android.material.datepicker.MaterialDatePicker<androidx.core.util.Pair<Long, Long>> picker =
                com.google.android.material.datepicker.MaterialDatePicker.Builder.dateRangePicker()
                        .setTitleText("Show records between")
                        .setSelection(new androidx.core.util.Pair<>((t - 90) * 86_400_000L, t * 86_400_000L))
                        .build();
        picker.addOnPositiveButtonClickListener(sel -> {
            if (sel == null || sel.first == null || sel.second == null) return;
            histFrom = (int) Math.floorDiv(sel.first, 86_400_000L);
            histTo = (int) Math.floorDiv(sel.second, 86_400_000L);
            histRange = 3;
            render();
        });
        picker.addOnDismissListener(d -> render()); // a cancelled pick puts the chips back
        picker.show(getSupportFragmentManager(), "historyDates");
    }

    /** True when a day passes the date filter. */
    private boolean inRange(int day, int t) {
        switch (histRange) {
            case 1: return day >= t - 91 && day <= t;
            case 2: return CycleLogic.cal(day).get(Calendar.YEAR) == CycleLogic.cal(t).get(Calendar.YEAR);
            case 3: return histFrom == AppData.NONE || (day >= histFrom && day <= histTo);
            default: return true;
        }
    }

    private boolean matches(String text) {
        String q = histQuery.trim().toLowerCase(Locale.ROOT);
        return q.isEmpty() || text.toLowerCase(Locale.ROOT).contains(q);
    }

    /** What a day's log says, in short. */
    private static String logSummary(DayLog l) {
        List<String> bits = new ArrayList<>();
        if (l.flow != null) bits.add("Flow: " + l.flow);
        if (l.mood != null) bits.add("Mood: " + l.mood);
        if (!l.symptoms.isEmpty()) bits.add(TextUtils.join(", ", l.symptoms));
        if (l.sleep != null) bits.add("Sleep: " + l.sleep);
        if (l.alcohol != null) bits.add("Alcohol: " + l.alcohol);
        if (l.exercise != null) bits.add("Exercise: " + l.exercise);
        return TextUtils.join(" · ", bits);
    }

    private void fillHistory(LinearLayout list, CycleLogic.Result r, int t) {
        list.removeAllViews();
        boolean filtered = histRange != 0 || (histTab != 0 && !histQuery.trim().isEmpty());
        if (histTab == 0) {
            MaterialButton addPast = Ui.tonal(this, "Add a past period");
            addPast.setOnClickListener(v -> addPastPeriod());
            list.addView(addPast, weightless(0, Ui.GAP * 2, 0, Ui.GAP, dp(48)));
            if (r.hasData()) {
                LinearLayout sg = Ui.group(this);
                LinearLayout stats = Ui.row(this, w("Coming up and her numbers"), null, true);
                Ui.tappable(stats, v -> cycleSheet());
                Ui.add(sg, stats);
                list.addView(sg, lp(0, 0, 0, Ui.GAP * 2));
            }
            LinearLayout pg = Ui.group(this);
            int shown = 0;
            for (int i = r.periods.size() - 1; i >= 0; i--) {
                CycleLogic.Period p = r.periods.get(i);
                if (!inRange(p.start, t)) continue;
                shown++;
                String sub = (p.open ? "Still on, day " + (t - p.start + 1) : p.len + (p.len == 1 ? " day" : " days") + " · to " + CycleLogic.nice(p.end))
                        + (p.cycle > 0 ? " · cycle " + p.cycle + " days" : " · current cycle");
                LinearLayout row = recordRow(CycleLogic.niceYear(p.start), sub, null);
                row.setContentDescription("Period from " + CycleLogic.niceYear(p.start) + ", " + sub);
                Ui.tappable(row, v -> periodSheet(p));
                Ui.add(pg, row);
            }
            if (shown == 0) Ui.add(pg, Ui.empty(this, r.periods.isEmpty() ? "No periods logged yet.\nStart one on Today, or add a past period."
                    : "No periods in these dates."));
            list.addView(pg);
            if (shown > 0) list.addView(Ui.footer(this, "Newest first. Tap a period to see it, change its dates or delete it."));
        } else if (histTab == 1) {
            List<Integer> logged = new ArrayList<>(data.logs.keySet());
            Collections.sort(logged, Collections.reverseOrder());
            LinearLayout hg = Ui.group(this);
            int shown = 0;
            for (int day : logged) {
                DayLog l = data.logs.get(day);
                if (l == null || l.isEmpty() || !inRange(day, t)) continue;
                String sum = logSummary(l);
                if (!matches(CycleLogic.weekdayYear(day) + " " + sum + " " + (l.note == null ? "" : l.note))) continue;
                shown++;
                LinearLayout row = recordRow(CycleLogic.weekdayYear(day), sum.isEmpty() ? null : sum, l.note);
                row.setContentDescription("Daily log, " + CycleLogic.weekdayYear(day) + (sum.isEmpty() ? "" : ", " + sum));
                Ui.tappable(row, v -> openDay(day));
                Ui.add(hg, row);
            }
            if (shown == 0) Ui.add(hg, Ui.empty(this, data.logs.isEmpty() ? "Nothing logged yet.\nUse the Log tab, or tap a day on the Calendar."
                    : filtered ? "Nothing matches the search or dates." : "Nothing logged yet."));
            list.addView(hg, lp(0, Ui.GAP * 2, 0, 0));
            if (shown > 0) list.addView(Ui.footer(this, shown + (shown == 1 ? " day" : " days") + ", newest first. Tap a day to change or delete it."));
        } else {
            LinearLayout ig = Ui.group(this);
            int shown = 0, times = 0;
            for (List<Encounter> night : data.nightsNewestFirst()) {
                int n = night.get(0).night();
                if (!inRange(n, t)) continue;
                List<Encounter> keep = new ArrayList<>();
                for (Encounter e : night) if (matches(CycleLogic.weekdayYear(n) + " " + entryWords(e))) keep.add(e);
                if (keep.isEmpty()) continue;
                shown++;
                times += keep.size();
                LinearLayout head = new LinearLayout(this);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.setPadding(dp(Ui.SIDE), dp(Ui.GAP + 2), dp(Ui.SIDE), keep.size() > 1 ? dp(2) : 0);
                head.addView(Ui.text(this, CycleLogic.weekdayYear(n), 16, R.color.ink, Ui.MEDIUM), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                head.addView(Ui.text(this, night.size() == 1 ? "1 time" : night.size() + " times", 14, R.color.mute, Ui.REGULAR));
                Ui.add(ig, head);
                addNight(ig, keep, r, e -> entrySheet(e, e.day, null));
            }
            if (shown == 0) Ui.add(ig, Ui.empty(this, data.enc.isEmpty() ? "No Intimacy entries yet.\nLog one on the Log tab."
                    : "Nothing matches the search or dates."));
            LinearLayout addIn = Ui.actionRow(this, "♥  Add entry", R.color.berry);
            Ui.tappable(addIn, v -> entrySheet(null, CycleLogic.today(), null));
            Ui.add(ig, addIn);
            list.addView(ig, lp(0, Ui.GAP * 2, 0, 0));
            if (shown > 0) list.addView(Ui.footer(this, times + (times == 1 ? " entry" : " entries") + " on " + shown + (shown == 1 ? " night" : " nights")
                    + ", newest first. Times after midnight and before 06:00 count toward the night before. Tagged entries fall in the estimated fertile window."));
        }
    }

    /** The words an entry can be found by. */
    private String entryWords(Encounter e) {
        List<String> bits = new ArrayList<>();
        if (e.pending) bits.add("Details pending");
        if (e.protText() != null) bits.add(e.protText());
        if (e.pullText() != null) bits.add("Pulled out " + e.pullText());
        if (e.medLabel() != null) bits.add(e.medLabel());
        if (e.hasNote()) bits.add(e.note);
        bits.add(Encounter.timeText(this, e.minute));
        return TextUtils.join(" ", bits);
    }

    /** A compact record row: title, an optional grey line, an optional 1-line note, and a chevron. */
    private LinearLayout recordRow(String title, String sub, String note) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(Ui.ROW_MIN + 4));
        row.setPadding(dp(Ui.SIDE), dp(Ui.GAP + 2), dp(Ui.SIDE), dp(Ui.GAP + 2));
        LinearLayout left = column();
        left.addView(Ui.text(this, title, 16, R.color.ink, Ui.REGULAR));
        if (sub != null) left.addView(Ui.text(this, sub, 13, R.color.mute, Ui.REGULAR), lp(0, 2, 0, 0));
        if (note != null && !note.trim().isEmpty()) {
            TextView n = Ui.text(this, note.trim(), 13, R.color.mute, Ui.REGULAR);
            n.setMaxLines(1);
            n.setEllipsize(TextUtils.TruncateAt.END);
            left.addView(n, lp(0, 2, 0, 0));
        }
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.chevron(this));
        return row;
    }

    /** One period: its dates and lengths, change its dates, or delete it (asks first). */
    private void periodSheet(CycleLogic.Period p) {
        int t = CycleLogic.today();
        LinearLayout[] holder = new LinearLayout[1];
        BottomSheetDialog sheet = sheet(holder);
        LinearLayout col = holder[0];
        col.addView(Ui.text(this, "Period", 24, R.color.ink, Ui.BOLD), lp(4, 0, 0, Ui.GAP));
        LinearLayout g = Ui.group(this);
        Ui.add(g, Ui.row(this, "Started", CycleLogic.weekdayYear(p.start), false));
        Ui.add(g, Ui.row(this, "Ended", p.open ? "still on" : CycleLogic.weekdayYear(p.end), false));
        Ui.add(g, Ui.row(this, "Length", p.open ? "day " + (t - p.start + 1) : p.len + (p.len == 1 ? " day" : " days"), false));
        Ui.add(g, Ui.row(this, "Cycle", p.cycle > 0 ? p.cycle + " days" : "current cycle", false));
        col.addView(g);
        if (!p.open) {
            MaterialButton change = Ui.tonal(this, "Change dates");
            change.setOnClickListener(v -> { sheet.dismiss(); changePeriodDates(p); });
            col.addView(change, weightless(0, Ui.GAP * 3, 0, 0, dp(52)));
        } else {
            col.addView(Ui.footer(this, "This period is still on. End it on Today; fix single days on the Calendar."));
        }
        MaterialButton del = Ui.plain(this, "Delete period", R.color.danger);
        del.setOnClickListener(v -> dialog()
                .setTitle("Delete this period?")
                .setMessage(CycleLogic.niceYear(p.start) + " to " + CycleLogic.niceYear(p.end) + ". This cannot be undone.")
                .setNegativeButton("Keep", null)
                .setPositiveButton("Delete", (d, x) -> { CycleLogic.deletePeriod(data, p); Store.save(this); sheet.dismiss(); })
                .show());
        col.addView(del, lp(0, Ui.GAP, 0, 0));
        sheet.setOnDismissListener(d -> render());
        sheet.show();
    }

    /** New first and last day for a past period. The old days go only if the new dates are fine. */
    private void changePeriodDates(CycleLogic.Period p) {
        com.google.android.material.datepicker.MaterialDatePicker<androidx.core.util.Pair<Long, Long>> picker =
                com.google.android.material.datepicker.MaterialDatePicker.Builder.dateRangePicker()
                        .setTitleText("First and last day of this period")
                        .setSelection(new androidx.core.util.Pair<>(p.start * 86_400_000L, p.end * 86_400_000L))
                        .build();
        picker.addOnPositiveButtonClickListener(sel -> {
            if (sel == null || sel.first == null || sel.second == null) return;
            int a = (int) Math.floorDiv(sel.first, 86_400_000L), b = (int) Math.floorDiv(sel.second, 86_400_000L);
            if (!movePeriod(data, p, a, b, CycleLogic.today())) {
                Toast.makeText(this, "Those dates cannot be used: check that they end by today and are under 3 weeks.", Toast.LENGTH_LONG).show();
                return;
            }
            changed();
            Toast.makeText(this, "Saved: period from " + CycleLogic.nice(a) + " to " + CycleLogic.nice(b) + ".", Toast.LENGTH_SHORT).show();
        });
        picker.show(getSupportFragmentManager(), "changePeriod");
    }

    /** Moves a past period to new dates. Nothing changes when the new dates are not allowed. */
    static boolean movePeriod(AppData d, CycleLogic.Period p, int a, int b, int t) {
        java.util.TreeSet<Integer> before = new java.util.TreeSet<>(d.days);
        int open = d.open;
        CycleLogic.deletePeriod(d, p);
        if (CycleLogic.addPeriod(d, a, b, t) != null) {
            d.days.clear();
            d.days.addAll(before);
            d.open = open;
            return false;
        }
        return true;
    }

    // =================== More ===================
    /** Account, preferences, privacy and data, as short grouped menus. Details open in sheets or screens. */
    private void moreTab(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(Ui.eyebrow(this, "Settings and data"));
        col.addView(Ui.largeTitle(this, "More"));
        partnerSwitch(col);

        // ----- account
        col.addView(Ui.header(this, "Account"));
        LinearLayout ag = Ui.group(this);
        List<Cloud.Partner> spaces = Cloud.spaces(this);
        boolean on = Cloud.available(this), in = on && Cloud.signedIn(this);
        boolean linked = in && !spaces.isEmpty() && !Store.LOCAL.equals(spaces.get(0).coupleId);
        String acc = !on ? "Off" : !in ? "Sign in" : linked ? "Signed in" : "Not linked";
        LinearLayout account = menuRow("Account and sharing", "Sign in, invite code, link your phones", acc);
        Ui.tappable(account, v -> startActivity(new Intent(this, AccountActivity.class)));
        Ui.add(ag, account);
        String partner = !linked ? "Not connected" : spaces.size() > 1 ? spaces.size() + " partners" : Cloud.label(spaces.get(0));
        LinearLayout partnerRow = menuRow("Partner connection", linked ? (spaces.size() > 1 ? "Showing " + currentLabel() + " · tap to switch" : "Shared between your two phones")
                : "Data stays on this phone only", partner);
        Ui.tappable(partnerRow, v -> { if (spaces.size() > 1) choosePartner(spaces); else startActivity(new Intent(this, AccountActivity.class)); });
        Ui.add(ag, partnerRow);
        col.addView(ag);

        // ----- preferences
        col.addView(Ui.header(this, "Preferences"));
        LinearLayout pg = Ui.group(this);
        LinearLayout cyc = menuRow("Usual cycle length", "Used until two or more periods are logged", data.cyc + " days");
        Ui.tappable(cyc, v -> lengthSheet(true));
        Ui.add(pg, cyc);
        LinearLayout per = menuRow("Usual period length", "Used until a period has been logged", data.per + " days");
        Ui.tappable(per, v -> lengthSheet(false));
        Ui.add(pg, per);
        int ons = 0;
        for (String k : new String[]{Reminders.K_LOG, Reminders.K_WINDOW, Reminders.K_PERIOD}) if (Reminders.on(this, k, Store.space(this))) ons++;
        LinearLayout notif = menuRow("Notifications", "Evening nudge, fertile window, period", ons == 0 ? "Off" : ons + " on");
        Ui.tappable(notif, v -> notificationsSheet());
        Ui.add(pg, notif);
        col.addView(pg);

        // ----- privacy
        col.addView(Ui.header(this, "Privacy"));
        LinearLayout sg = Ui.group(this);
        LinearLayout word = menuRow("Change secret word", "The word that opens the app", null);
        Ui.tappable(word, v -> startActivity(new Intent(this, LockActivity.class).putExtra(LockActivity.EXTRA_CHANGE, true)));
        Ui.add(sg, word);
        LinearLayout lockNow = menuRow("Lock now", "Ask for the word right away", null);
        Ui.tappable(lockNow, v -> { Store.unlocked = false; goLock(); });
        Ui.add(sg, lockNow);
        if (Cloud.signedIn(this)) {
            LinearLayout out = Ui.actionRow(this, "Log out", R.color.danger);
            Ui.tappable(out, v -> confirmLogOut());
            Ui.add(sg, out);
        }
        col.addView(sg);
        col.addView(Ui.footer(this, "The app locks every time it is closed or left."));

        // ----- data
        col.addView(Ui.header(this, "Data management"));
        LinearLayout dg = Ui.group(this);
        LinearLayout share = menuRow("Share a backup", "All data as text, to keep somewhere private", null);
        Ui.tappable(share, v -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, data.toJson());
            Store.holdForExternal();
            startActivity(Intent.createChooser(i, "Save backup"));
        });
        LinearLayout load = menuRow("Load a backup", "Replaces the data now in the app", null);
        Ui.tappable(load, v -> loadBackup());
        LinearLayout importP = menuRow("Import from Excel or CSV", "Adds periods, Intimacy and habits; nothing is replaced", null);
        Ui.tappable(importP, v -> { Store.holdForExternal(); openPeriodsCsv.launch(new String[]{
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "text/csv", "text/comma-separated-values", "text/plain",
                "application/csv", "application/vnd.ms-excel", "application/octet-stream"}); });
        LinearLayout exportAll = menuRow("Export everything", "CSV files in one zip", null);
        Ui.tappable(exportAll, v -> confirmExport(true));
        LinearLayout exportIntim = menuRow("Export Intimacy log", "One CSV file", null);
        Ui.tappable(exportIntim, v -> confirmExport(false));
        Ui.add(dg, share);
        Ui.add(dg, load);
        Ui.add(dg, importP);
        Ui.add(dg, exportAll);
        Ui.add(dg, exportIntim);
        col.addView(dg);
        boolean shared = !Store.LOCAL.equals(Store.space(this));
        col.addView(Ui.footer(this, shared
                ? "Shared between your two phones (kept on this phone too, so it works offline). Backups and exports are plain text: keep them private."
                : "Data is saved only on this phone. Nothing is sent anywhere. Backups and exports are plain text: keep them private."));

        LinearLayout wg = Ui.group(this);
        LinearLayout wipe = Ui.actionRow(this, "Delete all data", R.color.danger);
        Ui.tappable(wipe, v -> dialog()
                .setTitle("Delete all data?")
                .setMessage(shared
                        ? "This deletes the shared data on BOTH phones and cannot be undone. Share a backup first if you want to keep it."
                        : "This cannot be undone. Share a backup first if you want to keep it.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete all", (d, x) -> { data.clearAll(); changed(); })
                .show());
        Ui.add(wg, wipe);
        col.addView(wg, lp(0, Ui.GAP * 3, 0, 0));
        col.addView(Ui.footer(this, w("Predictions are simple averages from her own history. They can be wrong. This app is not a birth control method or medical advice.")));
    }

    /** A menu row: title with a short grey description under it, an optional value, and a chevron. */
    private LinearLayout menuRow(String title, String desc, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(Ui.ROW_MIN + 8));
        row.setPadding(dp(Ui.SIDE), dp(Ui.GAP + 2), dp(Ui.SIDE), dp(Ui.GAP + 2));
        LinearLayout left = column();
        left.addView(Ui.text(this, title, 17, R.color.ink, Ui.REGULAR));
        if (desc != null) left.addView(Ui.text(this, desc, 13, R.color.mute, Ui.REGULAR), lp(0, 2, 0, 0));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) {
            TextView v = Ui.text(this, value, 15, R.color.mute, Ui.REGULAR);
            v.setGravity(Gravity.END);
            v.setMaxLines(1);
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setMaxWidth(dp(140));
            v.setPadding(dp(Ui.GAP), 0, 0, 0);
            row.addView(v);
        }
        row.addView(Ui.chevron(this));
        row.setContentDescription(title + (value != null ? ", " + value : "") + (desc != null ? ". " + desc : ""));
        return row;
    }

    /** Usual cycle or period length, changed with − and +. Saved at once. */
    private void lengthSheet(boolean cycle) {
        LinearLayout[] holder = new LinearLayout[1];
        BottomSheetDialog sheet = sheet(holder);
        LinearLayout col = holder[0];
        col.addView(Ui.text(this, cycle ? "Usual cycle length" : "Usual period length", 24, R.color.ink, Ui.BOLD), lp(4, 0, 0, Ui.GAP));
        LinearLayout g = Ui.group(this);
        col.addView(g);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            g.removeAllViews();
            if (cycle) Ui.add(g, stepper("Days", data.cyc, 15, 60, v -> { data.cyc = v; Store.save(this); draw[0].run(); }));
            else Ui.add(g, stepper("Days", data.per, 1, 14, v -> { data.per = v; Store.save(this); draw[0].run(); }));
        };
        draw[0].run();
        col.addView(Ui.footer(this, cycle ? w("From the first day of one period to the first day of the next. Once she has logged two or more periods, her own average is used instead.")
                : w("How many days her period usually lasts. Once she has logged a period, her own average is used instead.")));
        MaterialButton done = Ui.filled(this, "Done");
        done.setOnClickListener(v -> sheet.dismiss());
        col.addView(done, weightless(0, Ui.GAP * 3, 0, 0, dp(52)));
        sheet.setOnDismissListener(d -> render());
        sheet.show();
    }

    private void notificationsSheet() {
        LinearLayout[] holder = new LinearLayout[1];
        BottomSheetDialog sheet = sheet(holder);
        LinearLayout col = holder[0];
        col.addView(Ui.text(this, "Notifications", 24, R.color.ink, Ui.BOLD), lp(4, 0, 0, Ui.GAP));
        LinearLayout ng = Ui.group(this);
        col.addView(ng);
        notifyRefresh = () -> {
            ng.removeAllViews();
            Ui.add(ng, reminderRow(Notify.LOG, "Evening nudge to log", "21:00", Reminders.K_LOG));
            Ui.add(ng, reminderRow(Notify.WINDOW, "Fertile window starts", "09:00", Reminders.K_WINDOW));
            Ui.add(ng, reminderRow(Notify.PERIOD, w("Her period expected"), "09:00", Reminders.K_PERIOD));
        };
        notifyRefresh.run();
        col.addView(Ui.footer(this, "Every notification says only \"" + Notify.TEXT + "\". The small icon tells you which one it is."));
        MaterialButton done = Ui.filled(this, "Done");
        done.setOnClickListener(v -> sheet.dismiss());
        col.addView(done, weightless(0, Ui.GAP * 3, 0, 0, dp(52)));
        sheet.setOnDismissListener(d -> { notifyRefresh = null; render(); });
        sheet.show();
    }

    /** One notification switch with its icon. Turning one on asks for the notification permission if needed. */
    private View reminderRow(int type, String label, String time, String key) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(Ui.ROW_MIN + 8));
        row.setPadding(dp(Ui.SIDE), dp(Ui.GAP), dp(Ui.SIDE), dp(Ui.GAP));
        ImageView icon = new ImageView(this);
        icon.setImageResource(Notify.icon(type));
        icon.setColorFilter(color(R.color.white));
        icon.setBackground(Ui.rounded(this, R.color.accent_fill, 7));
        icon.setPadding(dp(5), dp(5), dp(5), dp(5));
        icon.setContentDescription(null);
        row.addView(icon, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout texts = column();
        texts.setPadding(dp(Ui.SIDE - 4), 0, dp(Ui.GAP), 0);
        texts.addView(Ui.text(this, label, 17, R.color.ink, Ui.REGULAR));
        texts.addView(Ui.text(this, time, 13, R.color.mute, Ui.REGULAR));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        MaterialSwitch sw = new MaterialSwitch(this);
        sw.setShowText(false);
        sw.setChecked(Reminders.on(this, key, Store.space(this)));
        sw.setContentDescription(label);
        sw.setOnCheckedChangeListener((b, on) -> {
            if (!b.isPressed()) return;
            if (on && Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                pendingFlag = key;
                Store.holdForExternal();
                askNotify.launch(Manifest.permission.POST_NOTIFICATIONS);
                b.setChecked(false);
                return;
            }
            if (on && !Notify.allowed(this)) {
                Toast.makeText(this, "Notifications are blocked. Allow them for this app in the phone settings.", Toast.LENGTH_LONG).show();
                b.setChecked(false);
                return;
            }
            Store.setFlag(this, Reminders.key(key, Store.space(this)), on);
            Reminders.schedule(this);
        });
        row.addView(sw);
        return row;
    }

    /** Export asks first: the files are plain text and are not locked by the secret word. */
    private void confirmExport(boolean everything) {
        List<Cloud.Partner> spaces = Cloud.spaces(this);
        if (everything && spaces.size() > 1) {
            String cur = currentLabel();
            dialog().setTitle("Export whose data?")
                    .setItems(new String[]{cur + " only", "All partners (one folder each)"}, (d, i) -> confirmExport(true, i == 1))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        confirmExport(everything, false);
    }

    private String currentLabel() {
        for (Cloud.Partner p : Cloud.spaces(this)) if (p.coupleId.equals(Store.space(this))) return Cloud.label(p);
        return "This phone";
    }

    private void confirmExport(boolean everything, boolean allPartners) {
        dialog()
                .setTitle("Export data")
                .setMessage(everything
                        ? "This saves period dates, Intimacy entries (date, time and all details) and habits as CSV files in one zip. The files are plain text and are NOT protected by your secret word. Keep them somewhere private."
                        : "This saves the Intimacy entries (date, time and all details) as one CSV file. The file is plain text and is NOT protected by your secret word. Keep it somewhere private.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Choose where to save", (d, x) -> {
                    int t = CycleLogic.today();
                    List<Cloud.Partner> spaces = Cloud.spaces(this);
                    // with several partners the file name says whose data it is
                    String who = spaces.size() > 1 ? "_" + ExportCsv.folder(allPartners ? "all" : currentLabel()) : "";
                    try {
                        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ENGLISH).format(new java.util.Date());
                        if (everything && allPartners) {
                            java.util.Map<String, AppData> all = new java.util.LinkedHashMap<>();
                            for (Cloud.Partner p : spaces) all.put(Cloud.label(p), Store.dataOf(this, p.coupleId));
                            exportBytes = ExportCsv.zipAll(all, t);
                            Store.holdForExternal(); saveZip.launch("nam_export" + who + "_" + stamp + ".zip");
                        } else if (everything) {
                            exportBytes = ExportCsv.zip(data, t);
                            Store.holdForExternal(); saveZip.launch("nam_export" + who + "_" + stamp + ".zip");
                        } else {
                            exportBytes = ExportCsv.bytes(ExportCsv.intimacy(data, t));
                            Store.holdForExternal(); saveCsv.launch("nam_intimacy" + who + "_" + stamp + ".csv");
                        }
                    } catch (IOException e) {
                        Toast.makeText(this, "Could not prepare the export.", Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    /** The "save as" screen came back: write the prepared file to the place the person picked. */
    private void writeExport(Uri uri) {
        byte[] bytes = exportBytes;
        exportBytes = null;
        if (uri == null || bytes == null) return; // cancelled
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new IOException("no stream");
            out.write(bytes);
            Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(this, "Could not save the file.", Toast.LENGTH_LONG).show();
        }
    }

    /** An Excel (.xlsx) or CSV file was picked: show what was found, add it only after a yes. */
    private void importPeriods(Uri uri) {
        if (uri == null) return; // cancelled
        byte[] bytes;
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("no stream");
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0 && buf.size() < 8_000_000; ) buf.write(b, 0, n);
            bytes = buf.toByteArray();
        } catch (IOException e) {
            Toast.makeText(this, "Could not read the file.", Toast.LENGTH_LONG).show();
            return;
        }
        int t = CycleLogic.today();
        ImportBook book;
        try {
            book = ImportBook.read(bytes, t, data.per);
        } catch (IOException | RuntimeException e) {
            dialog().setTitle("Could not read the file")
                    .setMessage("Pick an Excel file (.xlsx) with a sheet named Periods, or a CSV file in the periods.csv format.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        if (book.isEmpty()) {
            dialog().setTitle("Nothing to import")
                    .setMessage("Excel: sheets named Periods (start,end), Intimacy and Habits, with the same columns as the CSV exports. Other sheets are ignored.\n"
                            + "CSV: a periods.csv, intimacy.csv or habits.csv export:\nstart,end\n2026-02-09,2026-02-15")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String msg = book.summary(data)
                + "\n\nThey are added to " + (Cloud.spaces(this).size() > 1 ? currentLabel() + "'s" : w("her"))
                + " data. Nothing already in the app is removed or replaced.";
        dialog().setTitle("Import from " + (book.xlsx ? "Excel" : "CSV") + "?")
                .setMessage(msg)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Import", (d, x) -> {
                    int[] added = book.apply(data);
                    changed();
                    String done = added[0] + " period days, " + added[1] + " Intimacy entries, " + added[2] + " habit days added.";
                    Toast.makeText(this, added[0] + added[1] + added[2] == 0 ? "Nothing new: it was all there already." : done, Toast.LENGTH_LONG).show();
                })
                .show();
    }

    private void loadBackup() {
        EditText in = Ui.input(this, "Paste a backup here", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(4);
        in.setBackground(Ui.rounded(this, R.color.field, Ui.RADIUS));
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(24), dp(Ui.GAP), dp(24), 0);
        box.addView(in);
        dialog()
                .setTitle("Load a backup")
                .setMessage("This replaces the data now in the app.")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Load", (d, x) -> {
                    try {
                        data = AppData.fromJson(in.getText().toString());
                        Store.replace(this, data);
                        render();
                        Toast.makeText(this, "Your data was loaded.", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(this, "This does not look like data from this app.", Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    private interface OnInt { void on(int v); }

    private View stepper(String label, int value, int lo, int hi, OnInt cb) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(Ui.ROW_MIN + 8));
        row.setPadding(dp(Ui.SIDE), dp(Ui.GAP / 2), dp(Ui.GAP), dp(Ui.GAP / 2));
        row.addView(Ui.text(this, label, 17, R.color.ink, Ui.REGULAR), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        MaterialButton minus = Ui.tonal(this, "−"), plus = Ui.tonal(this, "+");
        for (MaterialButton b : new MaterialButton[]{minus, plus}) {
            b.setPadding(0, 0, 0, 0);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(dp(Ui.ROW_MIN - 8));
            b.setTextSize(20);
        }
        minus.setContentDescription("Less");
        plus.setContentDescription("More");
        minus.setEnabled(value > lo);
        plus.setEnabled(value < hi);
        minus.setOnClickListener(v -> cb.on(value - 1));
        plus.setOnClickListener(v -> cb.on(value + 1));
        TextView n = Ui.text(this, value + " d", 17, R.color.ink, Ui.MEDIUM);
        n.setGravity(Gravity.CENTER);
        row.addView(minus, new LinearLayout.LayoutParams(dp(Ui.ROW_MIN), dp(Ui.ROW_MIN - 8)));
        row.addView(n, new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(plus, new LinearLayout.LayoutParams(dp(Ui.ROW_MIN), dp(Ui.ROW_MIN - 8)));
        return row;
    }

    private void confirmLogOut() {
        dialog().setTitle("Log out?")
                .setMessage("The shared data is removed from this phone. It stays safe in your account and comes back when you sign in again.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Log out", (d, x) -> Cloud.signOut(this, () -> {
                    data = Store.data(this);
                    startActivity(new Intent(this, AccountActivity.class));
                }))
                .show();
    }

    // =================== partners ===================
    /**
     * With more than one partner he chooses whose cycle and log he is looking at. Everything on the
     * screens (periods, predictions, habits, Intimacy entries, reminders, export) follows the choice.
     */
    private void partnerSwitch(LinearLayout col) {
        List<Cloud.Partner> spaces = Cloud.spaces(this);
        if (spaces.size() < 2) return;
        String now = Store.space(this);
        Cloud.Partner cur = spaces.get(0);
        for (Cloud.Partner p : spaces) if (p.coupleId.equals(now)) cur = p;
        MaterialButton b = Ui.tonal(this, Cloud.label(cur) + "  ⌄");
        b.setMinHeight(dp(36));
        b.setTextSize(15);
        b.setCornerRadius(dp(18));
        b.setPadding(dp(Ui.SIDE), 0, dp(Ui.SIDE), 0);
        b.setContentDescription("Showing " + Cloud.label(cur) + ". Tap to choose another partner.");
        b.setOnClickListener(v -> choosePartner(spaces));
        LinearLayout wrap = new LinearLayout(this);
        wrap.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        col.addView(wrap, lp(Ui.SIDE, 0, Ui.SIDE, Ui.GAP));
    }

    private void choosePartner(List<Cloud.Partner> spaces) {
        String[] names = new String[spaces.size()];
        int at = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = Cloud.label(spaces.get(i));
            if (spaces.get(i).coupleId.equals(Store.space(this))) at = i;
        }
        dialog().setTitle("Show")
                .setSingleChoiceItems(names, at, (d, i) -> {
                    d.dismiss();
                    Store.setSpace(this, spaces.get(i).coupleId);
                    data = Store.data(this);
                    selected = AppData.NONE;
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Go to the History tab, on one of its sections (0 periods, 1 daily logs, 2 Intimacy). */
    private void showHistory(int section) {
        histTab = section;
        nav.setSelectedItemId(R.id.nav_history);
    }

    // =================== small helpers ===================
    /** On her own phone the app speaks to her: "My cycle", "how I feel". */
    private String w(String s) {
        return Cloud.isHer(this) ? firstPerson(s) : s;
    }

    static String firstPerson(String s) {
        return s.replace("how she feels", "how I feel").replace("How she feels", "How I feel")
                .replace("did she take", "did I take").replace("Did she take", "Did I take").replace("She took", "I took")
                .replaceAll("\\bHer\\b", "My").replaceAll("\\bher\\b", "my");
    }
    private AlertDialog.Builder dialog() { return new MaterialAlertDialogBuilder(this); }
    private int dp(float v) { return Ui.dp(this, v); }
    private int color(@ColorRes int id) { return ContextCompat.getColor(this, id); }

    private static int firstOfMonth(int day) {
        Calendar c = CycleLogic.cal(day);
        return CycleLogic.dayOf(c.get(Calendar.YEAR), c.get(Calendar.MONTH), 1);
    }

    private LinearLayout column() { return Ui.column(this); }

    private TextView center(TextView t) {
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) { return Ui.lp(this, l, t, r, b); }

    private LinearLayout.LayoutParams weightless(int l, int t, int r, int b, int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private LinearLayout.LayoutParams weight(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }
}
