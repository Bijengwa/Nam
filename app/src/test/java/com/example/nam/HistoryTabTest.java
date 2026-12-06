package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.tabs.TabLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;

/** History: three sections, newest first, search and date filters, open a record to change or delete it. Fake data only. */
@RunWith(RobolectricTestRunner.class)
public class HistoryTabTest {
    private int t;

    @Before
    public void setUp() {
        t = CycleLogic.today();
        AppData d = new AppData();
        for (int i = 0; i < 4; i++) { d.days.add(t - 200 + i); d.days.add(t - 40 + i); d.days.add(t - 10 + i); }
        DayLog a = d.logFor(t - 3); a.mood = "Calm"; a.note = "Fake picnic";
        DayLog b = d.logFor(t - 5); b.sleep = "7–8 h";
        d.enc.add(new Encounter(t - 2, 22 * 60, Encounter.PROT_YES, "Fake evening"));
        d.enc.add(new Encounter(t - 8, 21 * 60, Encounter.PROT_NO, null));
        d.sortEnc();
        Store.setSpace(RuntimeEnvironment.getApplication(), Store.LOCAL);
        Store.replace(RuntimeEnvironment.getApplication(), d);
    }

    static ViewGroup section(MainActivity a, int i) {
        ViewGroup c = TestViews.tab(a, R.id.nav_history);
        TabLayout tabs = find(c, TabLayout.class);
        tabs.selectTab(tabs.getTabAt(i));
        ShadowLooper.idleMainLooper();
        return TestViews.content(a);
    }

    @SuppressWarnings("unchecked")
    static <T extends View> T find(View v, Class<T> k) {
        if (k.isInstance(v)) return (T) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            T f = find(((ViewGroup) v).getChildAt(i), k);
            if (f != null) return f;
        }
        return null;
    }

    private static int indexOf(List<String> all, String s) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).equals(s)) return i;
        return -1;
    }

    private static void confirm() {
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void periodsNewestFirstAndOnlyPeriods() {
        MainActivity a = TestViews.open();
        ViewGroup c = section(a, 0);
        List<String> all = TestViews.texts(c);
        int newest = indexOf(all, CycleLogic.niceYear(t - 10)), older = indexOf(all, CycleLogic.niceYear(t - 40));
        assertTrue(newest >= 0 && older > newest);
        assertNull(TestViews.findPart(c, "Fake picnic"));
        assertNull(TestViews.findPart(c, "Fake evening"));
        assertEquals(View.GONE, find(c, EditText.class).getVisibility()); // no search for periods
    }

    @Test
    public void dateFilterHidesOlderPeriods() {
        MainActivity a = TestViews.open();
        ViewGroup c = section(a, 0);
        assertNotNull(TestViews.find(c, CycleLogic.niceYear(t - 200)));
        TestViews.tap(c, "3 months");
        c = TestViews.content(a);
        assertNull(TestViews.find(c, CycleLogic.niceYear(t - 200)));
        assertNotNull(TestViews.find(c, CycleLogic.niceYear(t - 40)));
        TestViews.tap(c, "All time");
        assertNotNull(TestViews.find(TestViews.content(a), CycleLogic.niceYear(t - 200)));
    }

    @Test
    public void dailyLogsSearchAndEmptyState() {
        MainActivity a = TestViews.open();
        ViewGroup c = section(a, 1);
        assertNotNull(TestViews.find(c, CycleLogic.weekdayYear(t - 3)));
        assertNotNull(TestViews.find(c, CycleLogic.weekdayYear(t - 5)));
        assertNull(TestViews.findPart(c, "Fake evening"));
        EditText search = find(c, EditText.class);
        assertEquals(View.VISIBLE, search.getVisibility());
        search.setText("picnic");
        assertNotNull(TestViews.find(c, CycleLogic.weekdayYear(t - 3)));
        assertNull(TestViews.find(c, CycleLogic.weekdayYear(t - 5)));
        search.setText("nothing like this");
        assertNotNull(TestViews.find(c, "Nothing matches the search or dates."));
        search.setText("");
    }

    @Test
    public void deletePeriodAsksFirst() {
        MainActivity a = TestViews.open();
        TestViews.tap(section(a, 0), CycleLogic.niceYear(t - 40));
        View sheet = TestViews.sheet();
        assertNotNull(TestViews.find(sheet, "Period"));
        TestViews.tap(sheet, "Delete period");
        assertTrue(Store.data(a).days.contains(t - 40)); // nothing yet: it asks first
        confirm();
        assertFalse(Store.data(a).days.contains(t - 40));
        assertTrue(Store.data(a).days.contains(t - 10));
    }

    @Test
    public void movePeriodKeepsDataWhenDatesAreWrong() {
        AppData d = Store.data(RuntimeEnvironment.getApplication());
        CycleLogic.Period p = CycleLogic.calc(d, t).periods.get(1); // the one 40 days ago
        assertTrue(MainActivity.movePeriod(d, p, t - 42, t - 38, t));
        assertTrue(d.days.contains(t - 42));
        assertFalse(d.days.contains(t - 37));
        int before = d.days.size();
        CycleLogic.Period q = CycleLogic.calc(d, t).periods.get(1);
        assertFalse(MainActivity.movePeriod(d, q, t - 5, t + 3, t)); // ends in the future: refused
        assertEquals(before, d.days.size());
        assertTrue(d.days.contains(t - 42));
    }

    @Test
    public void dailyLogOpensAndCanBeDeleted() {
        MainActivity a = TestViews.open();
        TestViews.tap(section(a, 1), CycleLogic.weekdayYear(t - 3));
        View sheet = TestViews.sheet();
        TestViews.tap(sheet, "Sad"); // edit: change the mood
        assertEquals("Sad", Store.data(a).logs.get(t - 3).mood);
        TestViews.tap(TestViews.sheet(), "Delete this day's log");
        assertNotNull(Store.data(a).logs.get(t - 3));
        confirm();
        assertNull(Store.data(a).logs.get(t - 3));
        assertTrue(Store.data(a).days.contains(t - 10)); // period days stay
    }

    @Test
    public void intimacyOnlyEntriesEditAndDelete() {
        MainActivity a = TestViews.open();
        ViewGroup c = section(a, 2);
        assertNull(TestViews.find(c, CycleLogic.niceYear(t - 40)));
        assertNull(TestViews.findPart(c, "Fake picnic"));
        View row = TestViews.findPart(c, "Fake evening");
        while (!row.isClickable()) row = (View) row.getParent();
        row.performClick();
        ShadowLooper.idleMainLooper();
        View sheet = TestViews.sheet();
        assertNotNull(TestViews.find(sheet, "Edit entry"));
        TestViews.tap(sheet, "Delete entry");
        assertEquals(2, Store.data(a).enc.size());
        confirm();
        assertEquals(1, Store.data(a).enc.size());
        assertNull(TestViews.findPart(TestViews.content(a), "Fake evening"));
    }

    @Test
    public void sectionIsKeptWhenComingBack() {
        MainActivity a = TestViews.open();
        section(a, 2);
        TestViews.tab(a, R.id.nav_today);
        ViewGroup c = TestViews.tab(a, R.id.nav_history);
        assertEquals(2, find(c, TabLayout.class).getSelectedTabPosition());
    }
}
