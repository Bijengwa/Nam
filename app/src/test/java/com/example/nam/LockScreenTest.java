package com.example.nam;

import static org.junit.Assert.assertEquals;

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
        assertEquals("Neno jipya", ((com.google.android.material.textfield.TextInputLayout) a.findViewById(R.id.wordBox)).getHint().toString());
    }

    @Test
    public void laterLaunchesOnlyAskForTheWord() {
        Store.unlocked = false;
        Store.setWord(RuntimeEnvironment.getApplication(), "test word");
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        assertEquals("Hayakuhusu, kama yanakuhusu tunaongelea nini!?", ((TextView) a.findViewById(R.id.lockLine)).getText().toString());
        assertEquals(View.GONE, a.findViewById(R.id.word2Box).getVisibility());
    }
}
