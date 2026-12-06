package com.example.nam;

import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;

/** Opens every tab of the main screen with some data in it. A crash here fails the test. */
@RunWith(RobolectricTestRunner.class)
public class ScreensTest {
    @Before
    public void setUp() {
        AppData d = new AppData();
        int t = CycleLogic.today();
        for (int i = 0; i < 5; i++) { d.days.add(t - 40 + i); d.days.add(t - 12 + i); }
        Encounter e = new Encounter(t - 1, 21 * 60, Encounter.PROT_YES, "note");
        e.pull = Encounter.PULL_NA;
        e.med = Encounter.MED_OTHER;
        e.medText = "x";
        d.enc.add(e);
        DayLog l = d.logFor(t - 2);
        l.mood = "Calm";
        l.sleep = "7–8 h";
        Store.replace(RuntimeEnvironment.getApplication(), d);
        Store.unlocked = true;
    }

    private MainActivity open() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        return c.get();
    }

    private void showTab(MainActivity a, int id) {
        BottomNavigationView nav = a.findViewById(R.id.nav);
        nav.setSelectedItemId(id);
        ViewGroup content = a.findViewById(R.id.content);
        assertTrue("tab " + id + " drew nothing", content.getChildCount() > 0);
    }

    @Test
    public void todayOpens() { showTab(open(), R.id.nav_today); }

    @Test
    public void calendarOpens() { showTab(open(), R.id.nav_calendar); }

    @Test
    public void logOpens() { showTab(open(), R.id.nav_log); }

    @Test
    public void historyOpens() { showTab(open(), R.id.nav_history); }

    @Test
    public void moreOpens() { showTab(open(), R.id.nav_more); }

    @Test
    public void exactlyFiveTabsInOrder() {
        BottomNavigationView nav = open().findViewById(R.id.nav);
        int[] want = {R.id.nav_today, R.id.nav_calendar, R.id.nav_log, R.id.nav_history, R.id.nav_more};
        org.junit.Assert.assertEquals(5, nav.getMenu().size());
        for (int i = 0; i < 5; i++) org.junit.Assert.assertEquals(want[i], nav.getMenu().getItem(i).getItemId());
    }

    /**
     * The History crash on the phone: a Material 3 switch inside the old MaterialComponents theme
     * asked SwitchCompat to draw on/off text that was null (NPE in StaticLayout during measure).
     * Every switch (now in More → Notifications) must either not show text or have that text.
     */
    @Test
    public void switchesNeverDrawNullText() {
        MainActivity a = open();
        showTab(a, R.id.nav_more);
        TestViews.tap(a.findViewById(R.id.content), "Notifications"); // the switches live in the Notifications sheet
        int[] found = {0};
        visit(TestViews.sheet(), v -> {
            if (v instanceof SwitchCompat) {
                SwitchCompat s = (SwitchCompat) v;
                found[0]++;
                assertTrue("switch would draw null text",
                        !s.getShowText() || (s.getTextOn() != null && s.getTextOff() != null));
            }
        });
        assertTrue("no switches found in Notifications", found[0] > 0);
    }

    private interface Visit { void on(View v); }

    private static void visit(View v, Visit cb) {
        cb.on(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) visit(g.getChildAt(i), cb);
        }
    }
}
