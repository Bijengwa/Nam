package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Today is a short overview: ring, period action, today's risk, next period, and the details one tap away. Fake data only. */
@RunWith(RobolectricTestRunner.class)
public class TodayTabTest {
    private int t;

    @Before
    public void setUp() {
        t = CycleLogic.today();
        AppData d = new AppData();
        for (int k = 1; k <= 4; k++) for (int i = 0; i < 5; i++) d.days.add(t - 12 - 29 * (k - 1) + i);
        d.enc.add(new Encounter(t - 1, 22 * 60, Encounter.PROT_YES, null));
        Store.setSpace(RuntimeEnvironment.getApplication(), Store.LOCAL);
        Store.replace(RuntimeEnvironment.getApplication(), d);
    }

    @Test
    public void showsTheOverviewOnly() {
        ViewGroup c = TestViews.tab(TestViews.open(), R.id.nav_today);
        CycleLogic.Result r = CycleLogic.calc(Store.data(RuntimeEnvironment.getApplication()), t);
        assertNotNull(TestViews.find(c, "Her period started today"));
        assertNotNull(TestViews.findPart(c, "Today: "));                      // today's fertility status
        assertNotNull(TestViews.find(c, r.phaseOf(t).text()));               // the per-phase counter
        assertNotNull(TestViews.find(c, "likely " + CycleLogic.niceRange(r.next, r.nextLate)));
        assertNotNull(TestViews.find(c, "Coming up and her numbers"));
        // moved away from Today
        for (String gone : new String[]{"COMING UP", "HER NUMBERS", "INTIMACY", "＋  Log now", "Add a past period", "Log how she feels"})
            assertNull("still on Today: " + gone, TestViews.find(c, gone));
    }

    @Test
    public void detailsSheetHasNumbersAndComingUp() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_today), "Coming up and her numbers");
        View sheet = TestViews.sheet();
        assertNotNull(TestViews.find(sheet, "HER NUMBERS"));
        assertNotNull(TestViews.find(sheet, "COMING UP"));
        assertNotNull(TestViews.find(sheet, "Average cycle"));
        assertNotNull(TestViews.findPart(sheet, "Her cycle 3 · "));
    }

    @Test
    public void startAndEndThePeriod() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_today), "Her period started today");
        AppData d = Store.data(a);
        assertEquals(t, d.open);
        assertTrue(d.days.contains(t));
        assertNotNull(TestViews.find(TestViews.content(a), "Saved: period started on " + CycleLogic.nice(t) + "."));
        TestViews.tap(TestViews.content(a), "Her period ended today");
        assertEquals(AppData.NONE, d.open);
        assertTrue(d.days.contains(t));
    }
}
