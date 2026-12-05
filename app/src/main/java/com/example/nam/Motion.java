package com.example.nam;

import android.content.Context;
import android.provider.Settings;

/** Respects the phone's "Remove animations" setting (animator scale 0). */
public final class Motion {
    private Motion() {}

    public static boolean enabled(Context c) {
        return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
    }
}
