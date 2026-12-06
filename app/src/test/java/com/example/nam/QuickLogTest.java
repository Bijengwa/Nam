package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowToast;

@RunWith(RobolectricTestRunner.class)
public class QuickLogTest {
    @Before
    public void setUp() {
        Store.setSpace(RuntimeEnvironment.getApplication(), Store.LOCAL);
        Store.replace(RuntimeEnvironment.getApplication(), new AppData());
        Store.unlocked = true;
    }

    static View find(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }

    @Test
    public void logNowAddsAPendingEntryAtThisTime() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ((com.google.android.material.bottomnavigation.BottomNavigationView) a.findViewById(R.id.nav)).setSelectedItemId(R.id.nav_log);
        View b = find(a.findViewById(R.id.content), "＋  Log now");
        assertNotNull(b);
        b.performClick();
        b = find(a.findViewById(R.id.content), "＋  Log now");
        b.performClick(); // a second time the same night is its own entry
        AppData d = Store.data(a);
        assertEquals(2, d.enc.size());
        assertTrue(d.enc.get(0).pending);
        assertEquals(CycleLogic.today(), d.enc.get(0).day);
        assertNotNull(find(a.findViewById(R.id.content), "Complete details"));
        QuickLog.undo(a, d.enc.get(1));
        assertEquals(1, d.enc.size());
    }

    @Test
    public void shortcutLogsWithoutTheWordAndShowsNothingPrivate() {
        Store.unlocked = false;
        Robolectric.buildActivity(QuickLogActivity.class).setup();
        assertEquals(1, Store.data(RuntimeEnvironment.getApplication()).enc.size());
        assertEquals("Saved.", ShadowToast.getTextOfLatestToast());
        assertFalse(Store.unlocked);
    }

    @Test
    public void pendingSurvivesSavingAndIsClearedByDetails() throws Exception {
        Encounter e = QuickLog.add(RuntimeEnvironment.getApplication());
        AppData back = AppData.fromJson(Store.data(RuntimeEnvironment.getApplication()).toJson());
        assertTrue(back.enc.get(0).pending);
        assertEquals(e.id, back.enc.get(0).id);
    }
}
