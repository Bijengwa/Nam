package com.example.nam;

import android.app.Activity;
import android.os.Bundle;

/** Target of the app-icon shortcut: logs, says "Saved." and closes. No screen, no data shown. */
public class QuickLogActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        QuickLog.addQuietly(this);
        finish();
    }
}
