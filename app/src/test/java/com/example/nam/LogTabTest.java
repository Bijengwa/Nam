package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The Log tab: the daily check-in saves at once, flow only on period days, and the Intimacy section. Fake data only. */
@RunWith(RobolectricTestRunner.class)
public class LogTabTest {
    private int t;

    @Before
    public void setUp() {
        t = CycleLogic.today();
        Store.setSpace(RuntimeEnvironment.getApplication(), Store.LOCAL);
        Store.replace(RuntimeEnvironment.getApplication(), new AppData());
    }

    @Test
    public void checkInChipsSaveForToday() {
        MainActivity a = TestViews.open();
        ViewGroup c = TestViews.tab(a, R.id.nav_log);
        assertNotNull(TestViews.find(c, "DAILY CHECK-IN"));
        TestViews.tap(c, "Calm");
        TestViews.tap(TestViews.content(a), "Cramps");
        DayLog l = Store.data(a).logs.get(t);
        assertNotNull(l);
        assertEquals("Calm", l.mood);
        assertTrue(l.symptoms.contains("Cramps"));
        // tapping again removes it, and an empty day is not kept
        TestViews.tap(TestViews.content(a), "Calm");
        TestViews.tap(TestViews.content(a), "Cramps");
        assertNull(Store.data(a).logs.get(t));
    }

    @Test
    public void noteSavesWhileTyping() {
        MainActivity a = TestViews.open();
        ViewGroup c = TestViews.tab(a, R.id.nav_log);
        EditText note = null;
        for (View v : all(c)) if (v instanceof EditText && "Anything to remember".contentEquals(((EditText) v).getHint())) note = (EditText) v;
        assertNotNull(note);
        note.setText("Fake note");
        assertEquals("Fake note", Store.data(a).logs.get(t).note);
    }

    @Test
    public void flowOnlyOnPeriodDays() {
        MainActivity a = TestViews.open();
        assertNull(TestViews.find(TestViews.tab(a, R.id.nav_log), "FLOW"));
        AppData d = Store.data(a);
        CycleLogic.startOrEnd(d, t, t);
        Store.save(a);
        TestViews.tab(a, R.id.nav_today);
        ViewGroup c = TestViews.tab(a, R.id.nav_log);
        assertNotNull(TestViews.find(c, "FLOW"));
        TestViews.tap(c, "Medium");
        assertEquals("Medium", Store.data(a).logs.get(t).flow);
    }

    @Test
    public void quickLogThenCompletePendingDetails() {
        MainActivity a = TestViews.open();
        ViewGroup c = TestViews.tab(a, R.id.nav_log);
        TestViews.tap(c, "＋  Log now");
        AppData d = Store.data(a);
        assertEquals(1, d.enc.size());
        assertTrue(d.enc.get(0).pending);
        TestViews.tap(TestViews.content(a), "Complete details");
        View sheet = TestViews.sheet();
        assertNotNull(TestViews.find(sheet, "Logged with one tap. Add protection, what she took, a note, or fix the time."));
        // the pending entry's row opens the entry sheet; saving marks the details as done
        View row = TestViews.findPart(sheet, "Details pending");
        while (!row.isClickable()) row = (View) row.getParent();
        row.performClick();
        View edit = TestViews.sheet();
        assertNotNull(TestViews.find(edit, "Edit entry"));
        TestViews.tap(edit, "Protected");
        TestViews.tap(edit, "Save");
        assertFalse(d.enc.get(0).pending);
        assertEquals(Encounter.PROT_YES, d.enc.get(0).prot);
        assertNull(TestViews.find(TestViews.tab(a, R.id.nav_log), "Complete details"));
    }

    @Test
    public void recentShowsThreeAndSeeAllOpensHistory() {
        AppData d = new AppData();
        for (int i = 1; i <= 5; i++) d.enc.add(new Encounter(t - 3 * i, 21 * 60, Encounter.PROT_YES, null));
        d.sortEnc();
        Store.replace(RuntimeEnvironment.getApplication(), d);
        MainActivity a = TestViews.open();
        ViewGroup c = TestViews.tab(a, R.id.nav_log);
        assertNotNull(TestViews.find(c, "RECENT"));
        int rows = 0;
        for (String s : TestViews.texts(c))
            for (int k = 1; k <= 5; k++) if (s.startsWith(CycleLogic.weekdayYear(t - 3 * k) + " · ")) rows++;
        assertEquals(3, rows);
        assertNull(TestViews.findPart(c, CycleLogic.weekdayYear(t - 12)));
        TestViews.tap(c, "See all in History");
        assertEquals(R.id.nav_history, ((BottomNavigationView) a.findViewById(R.id.nav)).getSelectedItemId());
    }

    static java.util.List<View> all(View v) {
        java.util.List<View> out = new java.util.ArrayList<>();
        out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) out.addAll(all(((ViewGroup) v).getChildAt(i)));
        return out;
    }
}
