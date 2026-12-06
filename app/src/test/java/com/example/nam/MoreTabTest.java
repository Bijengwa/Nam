package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.DialogInterface;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** The More tab: grouped menus, and every action still reaches the same feature. Fake data only. */
@RunWith(RobolectricTestRunner.class)
public class MoreTabTest {
    @Before
    public void setUp() {
        Store.setSpace(RuntimeEnvironment.getApplication(), Store.LOCAL);
        AppData d = new AppData();
        d.days.add(CycleLogic.today() - 20);
        Store.replace(RuntimeEnvironment.getApplication(), d);
    }

    static String fixture() throws Exception {
        try (InputStream in = MoreTabTest.class.getClassLoader().getResourceAsStream("fake_backup_existing_format.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void groupsAndRows() {
        ViewGroup c = TestViews.tab(TestViews.open(), R.id.nav_more);
        for (String s : new String[]{"ACCOUNT", "PREFERENCES", "PRIVACY", "DATA MANAGEMENT", "Account and sharing", "Partner connection",
                "Usual cycle length", "Usual period length", "Notifications", "Change secret word", "Lock now",
                "Share a backup", "Load a backup", "Import from Excel or CSV", "Export everything", "Export Intimacy log", "Delete all data"})
            assertNotNull("missing " + s, TestViews.find(c, s));
        assertNotNull(TestViews.find(c, "28 days"));
        assertNotNull(TestViews.find(c, "Not connected"));
    }

    @Test
    public void usualCycleLengthSheetSaves() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Usual cycle length");
        View sheet = TestViews.sheet();
        TestViews.tap(sheet, "+");
        TestViews.tap(TestViews.sheet(), "+");
        assertEquals(30, Store.data(a).cyc);
        TestViews.tap(TestViews.sheet(), "Done");
        assertNotNull(TestViews.find(TestViews.content(a), "30 days"));
    }

    @Test
    public void usualPeriodLengthSheetSaves() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Usual period length");
        TestViews.tap(TestViews.sheet(), "−");
        assertEquals(4, Store.data(a).per);
    }

    @Test
    public void notificationsSheetHasTheThreeSwitches() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Notifications");
        View sheet = TestViews.sheet();
        int[] n = {0};
        count(sheet, n);
        assertEquals(3, n[0]);
        assertNotNull(TestViews.find(sheet, "Fertile window starts"));
    }

    private static void count(View v, int[] n) {
        if (v instanceof SwitchCompat) n[0]++;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) count(((ViewGroup) v).getChildAt(i), n);
    }

    @Test
    public void lockNowLocks() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Lock now");
        assertFalse(Store.unlocked);
        assertEquals(LockActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void changeWordAndAccountOpenTheirScreens() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Change secret word");
        Intent i = shadowOf(a).getNextStartedActivity();
        assertEquals(LockActivity.class.getName(), i.getComponent().getClassName());
        assertTrue(i.getBooleanExtra(LockActivity.EXTRA_CHANGE, false));
        TestViews.tap(TestViews.content(a), "Account and sharing");
        assertEquals(AccountActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        assertTrue(Store.unlocked); // moving inside the app never locks it
    }

    @Test
    public void shareBackupSendsTheData() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Share a backup");
        Intent chooser = shadowOf(a).getNextStartedActivity();
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals(Store.data(a).toJson(), send.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test
    public void exportsAskFirst() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Export everything");
        assertNotNull(TestViews.findPart(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "NOT protected by your secret word"));
        ShadowDialog.getLatestDialog().dismiss();
        TestViews.tap(TestViews.content(a), "Export Intimacy log");
        assertNotNull(TestViews.findPart(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Intimacy entries"));
    }

    @Test
    public void loadBackupFromAnExistingFormatFile() throws Exception {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Load a backup");
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        EditText in = HistoryTabTest.find(d.getWindow().getDecorView(), EditText.class);
        in.setText(fixture());
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        AppData now = Store.data(a);
        assertEquals(14, now.days.size());
        assertEquals(2, now.enc.size());
        assertEquals(2, now.logs.size());
        assertEquals(29, now.cyc);
    }

    @Test
    public void deleteAllAsksFirst() {
        MainActivity a = TestViews.open();
        TestViews.tap(TestViews.tab(a, R.id.nav_more), "Delete all data");
        assertEquals(1, Store.data(a).days.size());
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        assertEquals(1, Store.data(a).days.size());
    }
}
