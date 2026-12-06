package com.example.nam;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLooper;

import java.util.Calendar;

/** The Calendar is unchanged: month navigation, and a tapped day opens its sheet. Fake data only. */
@RunWith(RobolectricTestRunner.class)
public class CalendarTabTest {
    private int t;

    @Before
    public void setUp() {
        t = CycleLogic.today();
        AppData d = new AppData();
        for (int i = 0; i < 5; i++) d.days.add(t - 20 + i);
        Store.setSpace(RuntimeEnvironment.getApplication(), Store.LOCAL);
        Store.replace(RuntimeEnvironment.getApplication(), d);
        Store.unlocked = true;
    }

    private static MonthView month(View v) { return HistoryTabTest.find(v, MonthView.class); }

    @Test
    public void monthNavigation() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        ViewGroup c = TestViews.tab(a, R.id.nav_calendar);
        assertNotNull(TestViews.find(c, CycleLogic.monthTitle(t)));
        TestViews.tap(c, "Next  ›");
        Calendar n = CycleLogic.cal(t);
        n.set(Calendar.DAY_OF_MONTH, 1);
        n.add(Calendar.MONTH, 1);
        int next = CycleLogic.dayOf(n.get(Calendar.YEAR), n.get(Calendar.MONTH), 1);
        assertNotNull(TestViews.find(TestViews.content(a), CycleLogic.monthTitle(next)));
        TestViews.tap(TestViews.content(a), "Today");
        TestViews.tap(TestViews.content(a), "‹  Previous");
        n.add(Calendar.MONTH, -2);
        int prev = CycleLogic.dayOf(n.get(Calendar.YEAR), n.get(Calendar.MONTH), 1);
        assertNotNull(TestViews.find(TestViews.content(a), CycleLogic.monthTitle(prev)));
    }

    @Test
    public void tappingADayOpensItsSheet() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        ViewGroup c = TestViews.tab(a, R.id.nav_calendar);
        MonthView mv = month(c);
        mv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        mv.layout(0, 0, 1080, mv.getMeasuredHeight());
        float x = mv.getWidth() * (3.5f / 7f), y = mv.getHeight() * 0.55f;
        long now = SystemClock.uptimeMillis();
        mv.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        mv.dispatchTouchEvent(MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, x, y, 0));
        ShadowLooper.idleMainLooper();
        View sheet = TestViews.sheet();
        boolean found = false;
        for (int d = t - 50; d <= t + 50; d++) if (TestViews.find(sheet, CycleLogic.longDay(d)) != null) found = true;
        assertTrue("the day sheet did not open with a date", found);
        assertNotNull(TestViews.find(sheet, "Done"));
    }
}
