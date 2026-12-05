package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class LockScreenTest {
    @Test
    public void firstLaunchClearlySetsANewWord() {
        Store.unlocked = false;
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        assertEquals("Chagua neno la siri", ((TextView) a.findViewById(R.id.lockLine)).getText().toString());
        assertEquals(View.VISIBLE, a.findViewById(R.id.word2Box).getVisibility());
        assertEquals("Neno jipya", ((TextView) a.findViewById(R.id.word)).getHint().toString());
    }

    @Test
    public void laterLaunchesOnlyAskForTheWord() {
        Store.unlocked = false;
        Store.setWord(RuntimeEnvironment.getApplication(), "test word");
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        TextView line = a.findViewById(R.id.lockLine);
        // shown on three lines, but it is the same sentence
        assertEquals("Hayakuhusu,\nkama yanakuhusu\ntunaongelea nini!?", line.getText().toString());
        assertEquals("Hayakuhusu, kama yanakuhusu tunaongelea nini!?", line.getText().toString().replace("\n", " "));
        assertEquals("Hayakuhusu, kama yanakuhusu tunaongelea nini!?", line.getContentDescription().toString());
        assertEquals(View.GONE, a.findViewById(R.id.word2Box).getVisibility());
    }

    private static void animations(boolean on) {
        android.provider.Settings.Global.putFloat(RuntimeEnvironment.getApplication().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, on ? 1f : 0f);
    }

    @Test
    public void rightWordOpensTheAppWhenAnimationsAreOff() {
        animations(false);
        Store.unlocked = false;
        Store.setWord(RuntimeEnvironment.getApplication(), "test word");
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        ((TextView) a.findViewById(R.id.word)).setText("Test Word");
        a.findViewById(R.id.lockGo).performClick();
        assertTrue(Store.unlocked);
        android.content.Intent next = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertEquals(MainActivity.class.getName(), next.getComponent().getClassName());
    }

    @Test
    public void rightWordShowsTheCheckMarkFirstWhenAnimated() {
        animations(true);
        Store.unlocked = false;
        Store.setWord(RuntimeEnvironment.getApplication(), "test word");
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        ((TextView) a.findViewById(R.id.word)).setText("test word");
        a.findViewById(R.id.lockGo).performClick();
        assertTrue(Store.unlocked);
        assertNull(org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull(org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
    }

    @Test
    public void wrongWordStaysLockedAndTheIconTurnsRed() {
        animations(false);
        Store.unlocked = false;
        Store.setWord(RuntimeEnvironment.getApplication(), "test word");
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        ((TextView) a.findViewById(R.id.word)).setText("nope");
        a.findViewById(R.id.lockGo).performClick();
        assertFalse(Store.unlocked);
        assertNotNull(((android.widget.ImageView) a.findViewById(R.id.personIcon)).getColorFilter());
        assertEquals("", ((TextView) a.findViewById(R.id.lockMsg)).getText().toString()); // no explanation, only the shake
    }

    @Test
    public void eyeShowsAndHidesTheWord() {
        animations(false);
        Store.unlocked = false;
        Store.setWord(RuntimeEnvironment.getApplication(), "test word");
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        TextView w = a.findViewById(R.id.word);
        assertTrue(w.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod);
        a.findViewById(R.id.eyeToggle).performClick();
        assertNull(w.getTransformationMethod());
        a.findViewById(R.id.eyeToggle).performClick();
        assertTrue(w.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod);
    }
}
