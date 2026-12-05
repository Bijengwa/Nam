package com.example.nam;

import android.app.DatePickerDialog;
import android.Manifest;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateFormat;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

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
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final String[] FLOW = {"Spotting", "Light", "Medium", "Heavy"};
    private static final String[] SYM = {"Cramps", "Headache", "Back pain", "Bloating", "Tender breasts", "Acne", "Tired", "Nausea", "Cravings", "Trouble sleeping"};
    private static final String[] SLEEP = {"Under 5 h", "5–6 h", "7–8 h", "9+ h"};
    private static final String[] ALCOHOL = {"None", "1–2 drinks", "3+ drinks"};
    private static final String[] EXERCISE = {"None", "Light", "Moderate", "Intense"};
    private static final String[] MOOD = {"Happy", "Calm", "Sad", "Angry", "Anxious", "Moody"};
    /** Ask for the word again after the app was away this long. */
    private static final long RELOCK_MS = 60_000;

    private AppData data;
    private FrameLayout content;
    private BottomNavigationView nav;
    private int tab = R.id.nav_today;
    private int pickDay;           // day chosen for "started/ended"
    private int monthFirst;        // 1st of the month shown in Calendar
    private int selected = AppData.NONE;
    private String flash;          // short message under the main button
    private byte[] exportBytes;     // file content waiting for the "save as" screen
    private final ActivityResultLauncher<String> saveZip =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"), this::writeExport);
    private final ActivityResultLauncher<String> saveCsv =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("text/csv"), this::writeExport);
    private String pendingFlag;    // reminder switch waiting for the notification permission
    private final ActivityResultLauncher<String> askNotify =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), ok -> {
                String key = pendingFlag;
                pendingFlag = null;
                if (key == null) return;
                if (ok) {
                    Store.setFlag(this, key, true);
                    Reminders.schedule(this);
                } else {
                    Toast.makeText(this, "Notifications are blocked. Allow them for this app in the phone settings.", Toast.LENGTH_LONG).show();
                }
                render();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Store.unlocked) { goLock(); return; }
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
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
        int t = CycleLogic.today();
        pickDay = t;
        monthFirst = firstOfMonth(t);
        nav.setOnItemSelectedListener(item -> { tab = item.getItemId(); render(); return true; });
        render();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (Store.leftAt > 0 && SystemClock.elapsedRealtime() - Store.leftAt > RELOCK_MS) {
            Store.unlocked = false;
            Store.leftAt = 0;
            goLock();
        } else if (content != null) {
            render(); // the day may have changed
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) Store.leftAt = SystemClock.elapsedRealtime();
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
        CycleLogic.Result r = CycleLogic.calc(data, t);
        content.removeAllViews();
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        LinearLayout col = column();
        col.setPadding(dp(18), dp(18), dp(18), dp(32));
        sv.addView(col);
        if (tab == R.id.nav_calendar) calendarTab(col, r, t);
        else if (tab == R.id.nav_history) historyTab(col, r, t);
        else todayTab(col, r, t);
        content.addView(sv);
    }

    // =================== Today ===================
    private void todayTab(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(text("Her cycle", 32, R.color.ink, true), lp(0, 0, 0, 14));
        LinearLayout card = card();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(card);

        String top, big, sub, status;
        boolean warn = false;
        if (!r.hasData()) {
            top = "Welcome"; big = "Start"; sub = "Mark her period";
            status = "Press \"Her period started\" when it begins. Add past periods on the Calendar tab.";
        } else if (r.inPeriod) {
            CycleLogic.Period p = r.periods.get(r.periods.size() - 1);
            top = "Period"; big = "Day " + (t - p.start + 1); sub = "Cycle day " + r.cycleDay;
            status = data.open != AppData.NONE ? "Her period is on. Press \"Her period ended\" when it stops." : "Today is marked as a period day.";
        } else if (r.late > 0) {
            top = "Cycle day"; big = String.valueOf(r.cycleDay); sub = r.late + (r.late == 1 ? " day late" : " days late");
            status = "Her period was expected on " + CycleLogic.nice(r.next) + ". Cycles often move by a few days.";
            warn = true;
        } else {
            int n = r.next - t;
            top = "Cycle day"; big = String.valueOf(r.cycleDay);
            sub = n == 0 ? "Period expected today" : "Next period in " + n + (n == 1 ? " day" : " days");
            status = "Next period expected around " + CycleLogic.nice(r.next) + (CycleLogic.inFertileWindow(r, t) ? ". Today may be a fertile day." : ".");
        }

        FrameLayout ringBox = new FrameLayout(this);
        RingView ring = new RingView(this);
        ring.setResult(r);
        ringBox.addView(ring, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        LinearLayout mid = column();
        mid.setGravity(Gravity.CENTER);
        mid.addView(center(text(top, 15, R.color.mute, false)));
        mid.addView(center(text(big, 40, R.color.ink, true)));
        mid.addView(center(text(sub, 15, R.color.mute, false)));
        ringBox.addView(mid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        card.addView(ringBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView st = center(text(status, 15, warn ? R.color.berry : R.color.mute, warn));
        card.addView(st, lp(0, 12, 0, 16));

        MaterialButton main = mainButton(data.open != AppData.NONE ? "Her period ended" : "Her period started");
        main.setOnClickListener(v -> {
            String err = CycleLogic.startOrEnd(data, pickDay, CycleLogic.today());
            if (err != null) { flash = err; render(); return; }
            boolean ended = data.open == AppData.NONE;
            flash = (ended ? "Saved: period ended on " : "Saved: period started on ") + CycleLogic.nice(pickDay) + ".";
            pickDay = CycleLogic.today();
            changed();
        });
        card.addView(main, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        String label = pickDay == t ? "Today" : pickDay == t - 1 ? "Yesterday" : CycleLogic.niceYear(pickDay);
        MaterialButton when = outlineButton("on " + label + "  ▾");
        when.setOnClickListener(v -> pickDate());
        card.addView(when, lp(0, 8, 0, 0));
        if (flash != null) {
            card.addView(center(text(flash, 14, R.color.mute, false)), lp(0, 6, 0, 0));
            flash = null;
        }
        MaterialButton log = outlineButton("Log symptoms for today");
        log.setOnClickListener(v -> openDay(CycleLogic.today()));
        card.addView(log, lp(0, 4, 0, 0));

        intimacyToday(col, r, t);

        col.addView(text("Her numbers", 22, R.color.ink, true), lp(0, 26, 0, 10));
        String[][] items = {
                {r.avgCycle + " days", "Average cycle" + (r.cycles.isEmpty() ? " (default setting)" : "")},
                {r.avgPeriod + " days", "Average period" + (r.doneCount == 0 ? " (default setting)" : "")},
                {r.hasData() ? (r.late > 0 ? r.late + " days late" : CycleLogic.nice(r.next)) : "–", "Next period"},
                {r.cycles.isEmpty() ? "–" : CycleLogic.min(r.cycles) + "–" + CycleLogic.max(r.cycles), "Shortest to longest cycle"}};
        for (int i = 0; i < 4; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.addView(stat(items[i]), weight(0, 0, 5, 10));
            row.addView(stat(items[i + 1]), weight(5, 0, 0, 10));
            col.addView(row);
        }
        col.addView(text(r.periods.isEmpty() ? "Log a few periods and her averages will show here."
                : "Based on " + r.periods.size() + " logged period" + (r.periods.size() > 1 ? "s" : "")
                + ". Averages use her last 6 cycles. Predictions get better as you log more.", 14, R.color.mute, false));
    }

    private View stat(String[] s) {
        LinearLayout c = card();
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        c.addView(text(s[0], 24, R.color.berry, true));
        c.addView(text(s[1], 13, R.color.mute, false));
        return c;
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
        LinearLayout card = card();
        col.addView(card);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        MaterialButton prev = roundButton("‹"), next = roundButton("›");
        prev.setContentDescription("Previous month");
        next.setContentDescription("Next month");
        prev.setOnClickListener(v -> { monthFirst = firstOfMonth(monthFirst - 1); render(); });
        next.setOnClickListener(v -> { monthFirst = firstOfMonth(monthFirst + 32); render(); });
        TextView title = text(CycleLogic.monthTitle(monthFirst), 19, R.color.ink, true);
        title.setGravity(Gravity.CENTER);
        head.addView(prev, new LinearLayout.LayoutParams(dp(48), dp(48)));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.addView(head, lp(0, 0, 0, 10));

        MonthView mv = new MonthView(this);
        mv.show(monthFirst, r, data.logs, data.encDays(), t, selected);
        mv.setOnDay(day -> { selected = day; render(); openDay(day); });
        card.addView(mv);

        ChipGroup key = new ChipGroup(this);
        key.addView(keyChip("Period", R.color.berry, R.color.white));
        key.addView(keyChip("Expected period", R.color.blush, R.color.berry));
        key.addView(keyChip("Fertile (guess)", R.color.lav, R.color.lav_ink));
        key.addView(keyChip("Ovulation (guess)", R.color.bg, R.color.lav_ink));
        key.addView(keyChip("♥ Intimacy", R.color.bg, R.color.berry));
        card.addView(key, lp(0, 10, 0, 0));

        col.addView(text("Tap any day to mark it as a period day, log flow, how she feels, mood and a note, or add an Intimacy entry.", 14, R.color.mute, false), lp(0, 14, 0, 0));
        MaterialButton back = outlineButton("Go to this month");
        back.setOnClickListener(v -> { monthFirst = firstOfMonth(t); render(); });
        if (monthFirst != firstOfMonth(t)) col.addView(back, lp(0, 10, 0, 0));
    }

    private Chip keyChip(String label, @ColorRes int bg, @ColorRes int fg) {
        Chip c = new Chip(this);
        c.setText(label);
        c.setClickable(false);
        c.setChipBackgroundColor(ColorStateList.valueOf(color(bg)));
        c.setTextColor(color(fg));
        c.setChipStrokeColor(ColorStateList.valueOf(color(fg)));
        c.setChipStrokeWidth(dp(1));
        c.setTextSize(12);
        c.setChipMinHeight(dp(30));
        return c;
    }

    /** The day sheet: period day on/off, flow, symptoms, mood, sleep, alcohol, exercise, note, intimacy. */
    private void openDay(int day) {
        int t = CycleLogic.today();
        selected = day;
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = column();
        col.setPadding(dp(20), dp(20), dp(20), dp(28));
        col.setBackgroundColor(color(R.color.bg));
        sv.addView(col);

        col.addView(text(CycleLogic.longDay(day), 22, R.color.ink, true), lp(0, 0, 0, 12));
        DayLog cur = data.logs.get(day);
        boolean isP = CycleLogic.allDays(data, t).contains(day);
        if (day > t) {
            col.addView(text("This day is in the future. You can mark periods only for today or earlier.", 14, R.color.mute, false));
        } else {
            MaterialButton tog = isP ? outlineButton("Period day · tap to remove") : mainButton("Mark as period day");
            tog.setOnClickListener(v -> {
                CycleLogic.toggleDay(data, day, CycleLogic.today());
                changed();
                sheet.dismiss();
                openDay(day);
            });
            col.addView(tog, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        }
        if (isP) {
            col.addView(label("Flow"));
            col.addView(chips(FLOW, cur == null ? null : Collections.singletonList(cur.flow), false, (v, on) -> {
                DayLog l = data.logFor(day);
                l.flow = on ? v : null;
                data.cleanLog(day);
                changed();
            }));
        }
        col.addView(label("How she feels"));
        col.addView(chips(SYM, cur == null ? null : new ArrayList<>(cur.symptoms), true, (v, on) -> {
            DayLog l = data.logFor(day);
            if (on) l.symptoms.add(v); else l.symptoms.remove(v);
            data.cleanLog(day);
            changed();
        }));
        col.addView(label("Mood"));
        col.addView(chips(MOOD, cur == null ? null : Collections.singletonList(cur.mood), false, (v, on) -> {
            DayLog l = data.logFor(day);
            l.mood = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(label("Sleep"));
        col.addView(chips(SLEEP, cur == null ? null : Collections.singletonList(cur.sleep), false, (v, on) -> {
            data.logFor(day).sleep = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(label("Alcohol"));
        col.addView(chips(ALCOHOL, cur == null ? null : Collections.singletonList(cur.alcohol), false, (v, on) -> {
            data.logFor(day).alcohol = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(label("Exercise"));
        col.addView(chips(EXERCISE, cur == null ? null : Collections.singletonList(cur.exercise), false, (v, on) -> {
            data.logFor(day).exercise = on ? v : null;
            data.cleanLog(day);
            changed();
        }));
        col.addView(label("Note"));
        EditText note = input("Anything you want to remember", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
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
        if (day <= t) {
            col.addView(label("Intimacy ♥"));
            addEntryList(col, data.encOn(day), CycleLogic.calc(data, t), false, e -> { sheet.dismiss(); entrySheet(e, day, () -> openDay(day)); });
            MaterialButton add = outlineButton("♥  Add entry");
            add.setOnClickListener(v -> { sheet.dismiss(); entrySheet(null, day, () -> openDay(day)); });
            col.addView(add, lp(0, 4, 0, 0));
        }
        MaterialButton done = mainButton("Done");
        done.setOnClickListener(v -> sheet.dismiss());
        col.addView(done, weightless(0, 18, 0, 0, dp(52)));

        sheet.setContentView(sv);
        sheet.setOnDismissListener(d -> render());
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    private interface OnChip { void on(String value, boolean checked); }

    private ChipGroup chips(String[] values, List<String> on, boolean multi, OnChip cb) {
        ChipGroup g = new ChipGroup(this);
        g.setSingleSelection(!multi);
        for (String v : values) {
            Chip c = new Chip(this);
            c.setText(v);
            c.setCheckable(true);
            c.setCheckedIconVisible(false);
            c.setChecked(on != null && on.contains(v));
            c.setTextSize(15);
            c.setChipMinHeight(dp(42));
            c.setChipBackgroundColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{color(R.color.berry), color(R.color.card)}));
            c.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{color(R.color.white), color(R.color.ink)}));
            c.setChipStrokeColor(ColorStateList.valueOf(color(R.color.line)));
            c.setChipStrokeWidth(dp(1));
            c.setOnClickListener(x -> cb.on(v, c.isChecked()));
            g.addView(c);
        }
        return g;
    }

    // =================== Intimacy ===================
    private interface OnEntry { void on(Encounter e); }

    /** Today tab: quick add, plus what was logged today (or the last entry). */
    private void intimacyToday(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(text("Intimacy ♥", 22, R.color.ink, true), lp(0, 26, 0, 10));
        LinearLayout card = card();
        col.addView(card);
        MaterialButton add = mainButton("♥  Add entry");
        add.setOnClickListener(v -> entrySheet(null, t, null));
        card.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        List<Encounter> today = data.encOn(t);
        if (!today.isEmpty()) {
            card.addView(label("Today"));
            addEntryList(card, today, r, false, e -> entrySheet(e, e.day, null));
        } else if (!data.enc.isEmpty()) {
            Encounter last = data.encNewestFirst().get(0);
            card.addView(text("Last entry: " + CycleLogic.weekdayYear(last.day) + ", " + Encounter.timeText(this, last.minute),
                    14, R.color.mute, false), lp(0, 10, 0, 0));
        } else {
            card.addView(text("Private log of dates and times, shown against the fertile days.", 14, R.color.mute, false), lp(0, 10, 0, 0));
        }
    }

    /** Rows for a list of entries. Entries in the estimated fertile window are tinted. */
    private void addEntryList(LinearLayout parent, List<Encounter> list, CycleLogic.Result r, boolean withDate, OnEntry cb) {
        for (Encounter e : list) {
            boolean fert = CycleLogic.inFertileWindow(r, e.day);
            LinearLayout row = column();
            GradientDrawable g = rounded(fert ? R.color.lav : R.color.card, 14);
            g.setStroke(dp(1), color(fert ? R.color.lav_ink : R.color.line));
            row.setBackground(g);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            String time = Encounter.timeText(this, e.minute);
            row.addView(text(withDate ? CycleLogic.weekdayYear(e.day) + " · " + time : time, 16, fert ? R.color.lav_ink : R.color.ink, true));
            StringBuilder sub = new StringBuilder();
            if (e.protText() != null) sub.append(e.protText());
            if (e.pullText() != null) sub.append(sub.length() > 0 ? " · " : "").append("Pulled out: ").append(e.pullText());
            if (e.medLabel() != null) sub.append(sub.length() > 0 ? " · " : "").append("She took: ").append(e.medLabel());
            if (fert) sub.append(sub.length() > 0 ? " · " : "").append("Fertile window");
            if (sub.length() > 0) {
                boolean risky = fert && e.prot != Encounter.PROT_YES;
                row.addView(text(sub.toString(), 13, risky ? R.color.berry : fert ? R.color.lav_ink : R.color.mute, risky));
            }
            if (e.hasNote()) row.addView(text(e.note.trim(), 14, fert ? R.color.lav_ink : R.color.mute, false));
            row.setClickable(true);
            row.setOnClickListener(v -> cb.on(e));
            row.setContentDescription("Entry at " + time);
            parent.addView(row, lp(0, 0, 0, 8));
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

        BottomSheetDialog sheet = new BottomSheetDialog(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = column();
        col.setPadding(dp(20), dp(20), dp(20), dp(28));
        col.setBackgroundColor(color(R.color.bg));
        sv.addView(col);
        col.addView(text(existing == null ? "Add entry ♥" : "Edit entry ♥", 22, R.color.ink, true), lp(0, 0, 0, 8));

        col.addView(label("Date and time"));
        LinearLayout when = new LinearLayout(this);
        MaterialButton dateBtn = outlineButton(CycleLogic.weekdayYear(day[0]));
        MaterialButton timeBtn = outlineButton(Encounter.timeText(this, minute[0]));
        dateBtn.setOnClickListener(v -> {
            Calendar c = CycleLogic.cal(day[0]);
            DatePickerDialog d = new DatePickerDialog(this, (dv, y, m, dd) -> {
                day[0] = CycleLogic.dayOf(y, m, dd);
                dateBtn.setText(CycleLogic.weekdayYear(day[0]));
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
            d.getDatePicker().setMaxDate(System.currentTimeMillis());
            d.show();
        });
        timeBtn.setOnClickListener(v -> new TimePickerDialog(this, (tv, h, m) -> {
            minute[0] = h * 60 + m;
            timeBtn.setText(Encounter.timeText(this, minute[0]));
        }, minute[0] / 60, minute[0] % 60, DateFormat.is24HourFormat(this)).show());
        when.addView(dateBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2);
        tl.leftMargin = dp(8);
        when.addView(timeBtn, tl);
        col.addView(when);

        col.addView(label("Protection (optional)"));
        col.addView(chips(new String[]{"Protected", "Unprotected"},
                existing == null || existing.prot == Encounter.PROT_NONE ? null
                        : Collections.singletonList(existing.prot == Encounter.PROT_YES ? "Protected" : "Unprotected"),
                false, (v, on) -> prot[0] = !on ? Encounter.PROT_NONE : v.equals("Protected") ? Encounter.PROT_YES : Encounter.PROT_NO));

        col.addView(label("Pulled out? (optional)"));
        String[] pullNames = {"Yes", "No", "Not applicable"};
        int[] pullVals = {Encounter.PULL_YES, Encounter.PULL_NO, Encounter.PULL_NA};
        col.addView(chips(pullNames, existing == null || existing.pull == Encounter.PULL_NONE ? null
                        : Collections.singletonList(existing.pullText()),
                false, (v, on) -> {
                    pull[0] = Encounter.PULL_NONE;
                    if (on) for (int i = 0; i < pullNames.length; i++) if (pullNames[i].equals(v)) pull[0] = pullVals[i];
                }));

        col.addView(label("Did she take anything? (optional)"));
        String[] medNames = {"None", "Daily pill", "Emergency pill", "Other"};
        int[] medVals = {Encounter.MED_NOTHING, Encounter.MED_DAILY, Encounter.MED_EMERGENCY, Encounter.MED_OTHER};
        EditText medText = input("What did she take?", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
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
        col.addView(medText, lp(0, 8, 0, 0));

        col.addView(label("Note (optional)"));
        EditText note = input("Anything you want to remember", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        note.setMinLines(2);
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        note.setGravity(Gravity.TOP);
        if (existing != null && existing.note != null) note.setText(existing.note);
        col.addView(note, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton save = mainButton("Save");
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
            new AlertDialog.Builder(this)
                    .setTitle(future ? "That time is in the future" : "Already logged")
                    .setMessage(future ? "This date and time have not happened yet. Save it anyway?"
                            : "There is already an entry at exactly this date and time. Save another one?")
                    .setNegativeButton("Go back", null)
                    .setPositiveButton("Save anyway", (d, x) -> doSave.run())
                    .show();
        });
        col.addView(save, weightless(0, 18, 0, 0, dp(52)));
        if (existing != null) {
            MaterialButton del = outlineButton("Delete entry");
            del.setTextColor(color(R.color.berry));
            del.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Delete this entry?")
                    .setMessage(CycleLogic.weekdayYear(existing.day) + ", " + Encounter.timeText(this, existing.minute))
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (d, x) -> {
                        data.enc.remove(existing);
                        Store.save(this);
                        sheet.dismiss();
                    })
                    .show());
            col.addView(del, lp(0, 6, 0, 0));
        }
        MaterialButton cancel = outlineButton("Cancel");
        cancel.setOnClickListener(v -> sheet.dismiss());
        col.addView(cancel, lp(0, 6, 0, 0));

        sheet.setContentView(sv);
        sheet.setOnDismissListener(d -> { render(); if (onClose != null) onClose.run(); });
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    // =================== History ===================
    private void historyTab(LinearLayout col, CycleLogic.Result r, int t) {
        col.addView(text("History", 32, R.color.ink, true), lp(0, 0, 0, 14));
        if (r.periods.isEmpty()) col.addView(text("No periods logged yet.", 15, R.color.mute, false));
        int mx = 35;
        for (int c : r.cycles) mx = Math.max(mx, c);
        for (int i = r.periods.size() - 1; i >= 0; i--) {
            CycleLogic.Period p = r.periods.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(12), 0, dp(12));
            LinearLayout left = column();
            left.addView(text(CycleLogic.niceYear(p.start), 16, R.color.ink, true));
            left.addView(text(p.open ? "Still on, day " + (t - p.start + 1)
                    : p.len + (p.len == 1 ? " day" : " days") + " · to " + CycleLogic.nice(p.end), 14, R.color.mute, false));
            LinearLayout bar = new LinearLayout(this);
            bar.setBackground(rounded(R.color.blush, 6));
            View fill = new View(this);
            fill.setBackground(rounded(R.color.berry, 6));
            float w = p.cycle > 0 ? Math.min(1f, p.cycle / (float) mx) : 0f;
            bar.setWeightSum(1f);
            bar.addView(fill, new LinearLayout.LayoutParams(0, dp(12), w));
            left.addView(bar, weightless(0, 8, 0, 4, dp(12)));
            left.addView(text(p.cycle > 0 ? "Cycle " + p.cycle + " days" : "Current cycle", 13, R.color.mute, false));
            row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            MaterialButton del = outlineButton("Delete");
            del.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Delete this period?")
                    .setMessage(CycleLogic.niceYear(p.start) + " to " + CycleLogic.niceYear(p.end))
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (d, x) -> { CycleLogic.deletePeriod(data, p); changed(); })
                    .show());
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dl.leftMargin = dp(12);
            row.addView(del, dl);
            col.addView(row);
            View line = new View(this);
            line.setBackgroundColor(color(R.color.line));
            col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        }

        col.addView(text("Her habits", 22, R.color.ink, true), lp(0, 28, 0, 4));
        List<Integer> logged = new ArrayList<>(data.logs.keySet());
        Collections.sort(logged, Collections.reverseOrder());
        if (logged.isEmpty()) {
            col.addView(text("Nothing logged yet. Tap a day on the Calendar to log mood, symptoms, sleep, alcohol, exercise or a note.", 14, R.color.mute, false));
        } else {
            col.addView(text("Newest first. Tap a day to see or change it.", 14, R.color.mute, false), lp(0, 0, 0, 8));
            for (int day : logged) {
                DayLog l = data.logs.get(day);
                LinearLayout row = column();
                GradientDrawable g = rounded(R.color.card, 14);
                g.setStroke(dp(1), color(R.color.line));
                row.setBackground(g);
                row.setPadding(dp(14), dp(10), dp(14), dp(10));
                row.addView(text(CycleLogic.weekdayYear(day), 16, R.color.ink, true));
                List<String> bits = new ArrayList<>();
                if (l.flow != null) bits.add("Flow: " + l.flow);
                if (l.mood != null) bits.add("Mood: " + l.mood);
                if (!l.symptoms.isEmpty()) bits.add(android.text.TextUtils.join(", ", l.symptoms));
                if (l.sleep != null) bits.add("Sleep: " + l.sleep);
                if (l.alcohol != null) bits.add("Alcohol: " + l.alcohol);
                if (l.exercise != null) bits.add("Exercise: " + l.exercise);
                if (!bits.isEmpty()) row.addView(text(android.text.TextUtils.join(" · ", bits), 13, R.color.mute, false));
                if (l.note != null && !l.note.trim().isEmpty()) row.addView(text(l.note.trim(), 14, R.color.mute, false));
                row.setClickable(true);
                row.setOnClickListener(v -> openDay(day));
                col.addView(row, lp(0, 0, 0, 8));
            }
        }

        col.addView(text("Intimacy ♥", 22, R.color.ink, true), lp(0, 28, 0, 4));
        List<Encounter> all = data.encNewestFirst();
        if (all.isEmpty()) {
            col.addView(text("Nothing logged yet. Add an entry from the Today tab or by tapping a day on the Calendar.", 14, R.color.mute, false));
        } else {
            col.addView(text(all.size() + (all.size() == 1 ? " entry" : " entries") + ", newest first. Tinted entries fall in the estimated fertile window. Tap one to edit or delete it.", 14, R.color.mute, false), lp(0, 0, 0, 8));
            addEntryList(col, all, r, true, e -> entrySheet(e, e.day, null));
        }
        MaterialButton addIn = outlineButton("♥  Add entry");
        addIn.setOnClickListener(v -> entrySheet(null, t, null));
        col.addView(addIn, lp(0, 6, 0, 0));

        col.addView(text("Settings", 22, R.color.ink, true), lp(0, 28, 0, 4));
        col.addView(text("Used until two or more periods have been logged.", 14, R.color.mute, false));
        col.addView(stepper("Usual cycle length", data.cyc, 15, 60, v -> { data.cyc = v; changed(); }));
        col.addView(stepper("Usual period length", data.per, 1, 14, v -> { data.per = v; changed(); }));
        col.addView(text("Notifications", 22, R.color.ink, true), lp(0, 28, 0, 4));
        col.addView(text("Every notification says only \"" + Notify.TEXT + "\". The small icon tells you which one it is.", 14, R.color.mute, false));
        col.addView(reminderRow(Notify.LOG, "Evening nudge to log something (21:00)", Reminders.K_LOG));
        col.addView(reminderRow(Notify.WINDOW, "Fertile window starting (09:00)", Reminders.K_WINDOW));
        col.addView(reminderRow(Notify.PERIOD, "Her period expected today (09:00)", Reminders.K_PERIOD));
        MaterialButton word = outlineButton("Change my secret word");
        word.setOnClickListener(v -> startActivity(new Intent(this, LockActivity.class).putExtra(LockActivity.EXTRA_CHANGE, true)));
        col.addView(word, lp(0, 12, 0, 0));

        col.addView(text("Your data", 22, R.color.ink, true), lp(0, 28, 0, 4));
        col.addView(text("Your data is saved only on this phone. Nothing is sent anywhere. Share a backup to keep a copy, for example in your notes or an email to yourself.", 14, R.color.mute, false));
        MaterialButton share = outlineButton("Share a backup");
        share.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, data.toJson());
            startActivity(Intent.createChooser(i, "Save backup"));
        });
        MaterialButton exportAll = outlineButton("Export everything (CSV files in a zip)");
        exportAll.setOnClickListener(v -> confirmExport(true));
        MaterialButton exportIntim = outlineButton("Export the Intimacy log only (CSV)");
        exportIntim.setOnClickListener(v -> confirmExport(false));
        MaterialButton load = outlineButton("Load a backup");
        load.setOnClickListener(v -> loadBackup());
        MaterialButton wipe = outlineButton("Delete all data");
        wipe.setTextColor(color(R.color.berry));
        wipe.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Delete all your data?")
                .setMessage("This cannot be undone. Share a backup first if you want to keep it.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete all", (d, x) -> { data.clearAll(); changed(); })
                .show());
        col.addView(share, lp(0, 10, 0, 0));
        col.addView(exportAll, lp(0, 4, 0, 0));
        col.addView(exportIntim, lp(0, 4, 0, 0));
        col.addView(load, lp(0, 4, 0, 0));
        col.addView(wipe, lp(0, 4, 0, 0));
        col.addView(text("Predictions are simple averages from her own history. They can be wrong. This app is not a birth control method or medical advice.", 13, R.color.mute, false), lp(0, 24, 0, 0));
    }

    /** One notification switch with its icon. Turning one on asks for the notification permission if needed. */
    private View reminderRow(int type, String label, String key) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, 0);
        ImageView icon = new ImageView(this);
        icon.setImageResource(Notify.icon(type));
        icon.setColorFilter(color(R.color.ink));
        icon.setContentDescription(null);
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = text(label, 16, R.color.ink, false);
        t.setPadding(dp(12), 0, dp(8), 0);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        // SwitchMaterial matches the app's MaterialComponents theme. (MaterialSwitch needs a Material 3
        // theme: here it tried to draw null on/off text and crashed History on the phone.)
        SwitchMaterial sw = new SwitchMaterial(this);
        sw.setShowText(false);
        sw.setChecked(Store.flag(this, key));
        sw.setContentDescription(label);
        sw.setOnCheckedChangeListener((b, on) -> {
            if (!b.isPressed()) return;
            if (on && Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                pendingFlag = key;
                askNotify.launch(Manifest.permission.POST_NOTIFICATIONS);
                b.setChecked(false);
                return;
            }
            if (on && !Notify.allowed(this)) {
                Toast.makeText(this, "Notifications are blocked. Allow them for this app in the phone settings.", Toast.LENGTH_LONG).show();
                b.setChecked(false);
                return;
            }
            Store.setFlag(this, key, on);
            Reminders.schedule(this);
        });
        row.addView(sw);
        return row;
    }

    /** Export asks first: the files are plain text and are not locked by the secret word. */
    private void confirmExport(boolean everything) {
        new AlertDialog.Builder(this)
                .setTitle("Export data")
                .setMessage(everything
                        ? "This saves period dates, Intimacy entries (date, time and all details) and habits as CSV files in one zip. The files are plain text and are NOT protected by your secret word. Keep them somewhere private."
                        : "This saves the Intimacy entries (date, time and all details) as one CSV file. The file is plain text and is NOT protected by your secret word. Keep it somewhere private.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Choose where to save", (d, x) -> {
                    int t = CycleLogic.today();
                    try {
                        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ENGLISH).format(new java.util.Date());
                        if (everything) {
                            exportBytes = ExportCsv.zip(data, t);
                            saveZip.launch("nam_export_" + stamp + ".zip");
                        } else {
                            exportBytes = ExportCsv.bytes(ExportCsv.intimacy(data, t));
                            saveCsv.launch("nam_intimacy_" + stamp + ".csv");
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

    private void loadBackup() {
        EditText in = input("Paste a backup here", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(4);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(in);
        new AlertDialog.Builder(this)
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
        row.setPadding(0, dp(10), 0, 0);
        row.addView(text(label, 16, R.color.ink, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        MaterialButton minus = roundButton("−"), plus = roundButton("+");
        minus.setEnabled(value > lo);
        plus.setEnabled(value < hi);
        minus.setOnClickListener(v -> cb.on(value - 1));
        plus.setOnClickListener(v -> cb.on(value + 1));
        TextView n = text(value + " d", 17, R.color.ink, true);
        n.setGravity(Gravity.CENTER);
        row.addView(minus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        row.addView(n, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(plus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return row;
    }

    // =================== small UI helpers ===================
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int color(@ColorRes int id) { return ContextCompat.getColor(this, id); }

    private static int firstOfMonth(int day) {
        Calendar c = CycleLogic.cal(day);
        return CycleLogic.dayOf(c.get(Calendar.YEAR), c.get(Calendar.MONTH), 1);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private GradientDrawable rounded(@ColorRes int fill, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color(fill));
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private LinearLayout card() {
        LinearLayout c = column();
        GradientDrawable g = rounded(R.color.card, 22);
        g.setStroke(dp(1), color(R.color.line));
        c.setBackground(g);
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        return c;
    }

    private TextView text(String s, int sp, @ColorRes int col, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(col));
        t.setTypeface(bold ? Typeface.create("sans-serif-medium", Typeface.BOLD) : Typeface.create("sans-serif", Typeface.NORMAL));
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private TextView center(TextView t) {
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 14, R.color.mute, false);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextSize(16);
        e.setTextColor(color(R.color.ink));
        e.setHintTextColor(color(R.color.mute));
        GradientDrawable g = rounded(R.color.card, 14);
        g.setStroke(dp(1), color(R.color.line));
        e.setBackground(g);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        return e;
    }

    private MaterialButton mainButton(String s) {
        MaterialButton b = new MaterialButton(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setCornerRadius(dp(28));
        b.setBackgroundTintList(ColorStateList.valueOf(color(R.color.berry)));
        b.setTextColor(color(R.color.white));
        return b;
    }

    private MaterialButton outlineButton(String s) {
        MaterialButton b = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setCornerRadius(dp(24));
        b.setTextColor(color(R.color.ink));
        b.setStrokeColor(ColorStateList.valueOf(color(R.color.line)));
        b.setMinHeight(dp(48));
        return b;
    }

    private MaterialButton roundButton(String s) {
        MaterialButton b = outlineButton(s);
        b.setTextSize(20);
        b.setPadding(0, 0, 0, 0);
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setCornerRadius(dp(24));
        return b;
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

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
