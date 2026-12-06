package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.ViewGroup;

import com.google.android.material.tabs.TabLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLooper;

/** Saved data in the existing format still loads, and moving through every tab and section changes nothing. Fake data only. */
@RunWith(RobolectricTestRunner.class)
public class DataCompatTest {
    @Test
    public void existingFormatRoundTrips() throws Exception {
        AppData d = AppData.fromJson(MoreTabTest.fixture());
        assertEquals(14, d.days.size());
        assertEquals(AppData.NONE, d.open);
        assertEquals(29, d.cyc);
        assertEquals(5, d.per);
        assertEquals(2, d.logs.size());
        assertEquals("Heavy", d.logs.get(CycleLogic.parseIso("2025-01-04")).flow);
        assertEquals(2, d.enc.size());
        Encounter older = null;
        for (Encounter e : d.enc) if (e.day == CycleLogic.parseIso("2025-02-10")) older = e;
        assertTrue(older.pending);                  // an entry saved before ids and zones existed
        String once = d.toJson();
        assertEquals(once, AppData.fromJson(once).toJson());
    }

    @Test
    public void visitingEveryTabLeavesDataUntouched() throws Exception {
        AppData d = AppData.fromJson(MoreTabTest.fixture());
        Store.setSpace(RuntimeEnvironment.getApplication(), Store.LOCAL);
        Store.replace(RuntimeEnvironment.getApplication(), d);
        String before = Store.data(RuntimeEnvironment.getApplication()).toJson();
        MainActivity a = TestViews.open();
        for (int id : new int[]{R.id.nav_calendar, R.id.nav_log, R.id.nav_history, R.id.nav_more, R.id.nav_today}) {
            ViewGroup c = TestViews.tab(a, id);
            if (id == R.id.nav_history) {
                TabLayout tabs = HistoryTabTest.find(c, TabLayout.class);
                for (int i = 0; i < 3; i++) { tabs.selectTab(tabs.getTabAt(i)); ShadowLooper.idleMainLooper(); }
            }
        }
        assertEquals(before, Store.data(a).toJson());
        assertTrue(Store.unlocked);
        // and what is saved on the phone is the same
        String saved = RuntimeEnvironment.getApplication().getSharedPreferences("nam_private", 0).getString("data", null);
        assertEquals(before, AppData.fromJson(saved).toJson());
    }
}
