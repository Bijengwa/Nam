package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;

/** The word is asked again every time the app is left, with no grace period. */
@RunWith(RobolectricTestRunner.class)
public class LockOnCloseTest {
    @Before
    public void setUp() {
        Store.unlocked = true;
        Store.shown = 0;
    }

    @Test
    public void leavingTheAppLocksItAtOnce() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        assertTrue(Store.unlocked);
        c.pause().stop(); // Home, Recents or the screen going off
        assertFalse(Store.unlocked);
    }

    @Test
    public void comingBackAfterLeavingShowsTheWordScreen() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        c.pause().stop();
        c.restart();
        Intent next = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull(next);
        assertEquals(LockActivity.class.getName(), next.getComponent().getClassName());
    }

    @Test
    public void aPickerOrShareSheetTheAppOpensDoesNotLockButLeavingThereAfterwardsDoes() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        Store.holdForExternal();
        c.pause().stop();
        assertTrue(Store.unlocked);          // import and export still work
        c.restart().resume();                // back from the picker
        assertTrue(Store.unlocked);
        c.pause().stop();                    // leaving later locks again
        assertFalse(Store.unlocked);
    }

    @Test
    public void movingBetweenTheAppsOwnScreensDoesNotLock() {
        ActivityController<MainActivity> main = Robolectric.buildActivity(MainActivity.class).setup();
        ActivityController<AccountActivity> account = Robolectric.buildActivity(AccountActivity.class).setup();
        main.pause().stop();                 // the account screen is now in front
        assertTrue(Store.unlocked);
        account.pause().stop();              // and now the app is left
        assertFalse(Store.unlocked);
    }

    @Test
    public void aRotationDoesNotLock() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        c.configurationChange();
        assertTrue(Store.unlocked);
    }
}
