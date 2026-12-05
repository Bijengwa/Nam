package com.example.nam;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/** Saves data and the secret word (only a salted hash of it) on the phone. */
public final class Store {
    private static final String PREFS = "nam_private";
    private static final String K_DATA = "data";
    private static final String K_SALT = "salt";
    private static final String K_HASH = "hash";
    private static final String K_FAILS = "fails";
    private static final String K_UNTIL = "until";
    /** Wrong words in a row before the screen makes the person wait. */
    private static final int FREE_TRIES = 5;

    private static AppData cache;
    /** True after the right word was given in this run of the app. */
    public static boolean unlocked = false;
    /** When the app last went to the background. */
    public static long leftAt = 0;

    private Store() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static AppData data(Context c) {
        if (cache == null) {
            String s = prefs(c).getString(K_DATA, null);
            try {
                cache = s == null ? new AppData() : AppData.fromJson(s);
            } catch (Exception e) {
                cache = new AppData();
            }
        }
        return cache;
    }

    public static void save(Context c) {
        prefs(c).edit().putString(K_DATA, data(c).toJson()).apply();
    }

    public static void replace(Context c, AppData d) {
        cache = d;
        save(c);
    }

    /** Hide the screen from screenshots, screen recording and the recent-apps preview. */
    public static void protectScreen(Activity a) {
        if (!BuildConfig.ALLOW_SCREENSHOTS) {
            a.getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    // ---------- small settings (kept apart from the tracker data) ----------
    public static boolean flag(Context c, String key) {
        return prefs(c).getBoolean(key, false);
    }

    public static void setFlag(Context c, String key, boolean on) {
        prefs(c).edit().putBoolean(key, on).apply();
    }

    // ---------- secret word ----------
    public static boolean hasWord(Context c) {
        return prefs(c).contains(K_HASH);
    }

    public static void setWord(Context c, String word) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String s = hex(salt);
        prefs(c).edit().putString(K_SALT, s).putString(K_HASH, hash(s, word)).apply();
    }

    public static boolean checkWord(Context c, String word) {
        SharedPreferences p = prefs(c);
        String s = p.getString(K_SALT, ""), h = p.getString(K_HASH, null);
        return h != null && MessageDigest.isEqual(h.getBytes(StandardCharsets.UTF_8),
                hash(s, word).getBytes(StandardCharsets.UTF_8));
    }

    /** Milliseconds the person still has to wait before trying a word again (0 = may try). */
    public static long waitMs(Context c) {
        return Math.max(0, prefs(c).getLong(K_UNTIL, 0) - System.currentTimeMillis());
    }

    /** Remember a wrong word. From the 5th wrong word in a row the waiting time doubles each time (30 s, 1 min, ...). */
    public static void wrongWord(Context c) {
        SharedPreferences p = prefs(c);
        int f = p.getInt(K_FAILS, 0) + 1;
        long until = 0;
        if (f >= FREE_TRIES) until = System.currentTimeMillis() + 30_000L * (1L << Math.min(f - FREE_TRIES, 6));
        p.edit().putInt(K_FAILS, f).putLong(K_UNTIL, until).apply();
    }

    public static void rightWord(Context c) {
        prefs(c).edit().remove(K_FAILS).remove(K_UNTIL).apply();
    }

    /** Words are checked without caring about capital letters or spaces at the ends. */
    public static String normal(String w) {
        return w == null ? "" : w.trim().toLowerCase(Locale.ROOT);
    }

    private static String hash(String salt, String word) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest((salt + ":" + normal(word)).getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < 20000; i++) b = md.digest(b);
            return hex(b);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.ROOT, "%02x", x));
        return sb.toString();
    }
}
