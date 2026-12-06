package com.example.nam;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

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

    /** Data of each space already read: "" = this phone only, otherwise a shared space (couple id). */
    private static final java.util.Map<String, AppData> cache = new java.util.HashMap<>();
    /** True after the right word was given in this run of the app. */
    public static boolean unlocked = false;
    /** How many of the app's own screens (word, main, account) are on screen right now. */
    static int shown = 0;
    private static long holdUntil = 0;
    /** The most time a file picker or share sheet may keep the app unlocked while it is open. */
    private static final long EXTERNAL_MS = 5 * 60_000L;

    private Store() {}

    // ---------- lock on close ----------
    // The word is asked again every time the app is left: Home, Recents, swiping it away, the screen going off.
    // There is no grace period. Two things do not count as leaving: moving between the app's own screens, and the
    // file picker or share sheet the app itself opens (call holdForExternal() just before opening one).

    /** Call from onStart of every screen that shows private data (or the word screen). */
    public static void screenStarted() {
        shown++;
        holdUntil = 0;
    }

    /** Call from onStop of the same screens. Locks when the last of them is gone, unless the app opened a picker/sheet. */
    public static void screenStopped(Activity a) {
        shown = Math.max(0, shown - 1);
        if (shown > 0 || a.isChangingConfigurations()) return;
        if (SystemClock.elapsedRealtime() < holdUntil) return;
        unlocked = false;
    }

    /** The app is about to open a file picker, a share sheet or a permission box: do not lock for that. */
    public static void holdForExternal() {
        holdUntil = SystemClock.elapsedRealtime() + EXTERNAL_MS;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- spaces ----------
    // Without an account everything lives in the local space "". Once linked, the shared data of each
    // pairing is kept (and works offline) in its own space, named by the couple id.
    public static final String LOCAL = "";
    private static final String K_SPACE = "space";

    /** The space the app shows now. */
    public static String space(Context c) { return prefs(c).getString(K_SPACE, LOCAL); }

    public static void setSpace(Context c, String space) { prefs(c).edit().putString(K_SPACE, space).apply(); }

    private static String key(String space) { return LOCAL.equals(space) ? K_DATA : K_DATA + "_" + space; }

    public static boolean hasSpace(Context c, String space) { return cache.containsKey(space) || prefs(c).contains(key(space)); }

    /** Data of the space shown now. */
    public static AppData data(Context c) { return dataOf(c, space(c)); }

    public static AppData dataOf(Context c, String space) {
        AppData d = cache.get(space);
        if (d == null) {
            String s = prefs(c).getString(key(space), null);
            try {
                d = s == null ? new AppData() : AppData.fromJson(s);
            } catch (Exception e) {
                d = new AppData();
            }
            cache.put(space, d);
        }
        return d;
    }

    /** Save the space shown now (and send it to the partner's phone when shared). */
    public static void save(Context c) { saveOf(c, space(c)); }

    public static void saveOf(Context c, String space) {
        saveLocal(c, space);
        if (!LOCAL.equals(space)) Sync.changed(c, space);
    }

    /** Save on this phone only (used when the change came from the partner's phone). */
    static void saveLocal(Context c, String space) {
        prefs(c).edit().putString(key(space), dataOf(c, space).toJson()).apply();
    }

    public static void replace(Context c, AppData d) {
        cache.put(space(c), d);
        save(c);
    }

    /** Put data into a space without sending it anywhere. */
    static void putLocal(Context c, String space, AppData d) {
        cache.put(space, d);
        saveLocal(c, space);
    }

    /** Forget a space's copy on this phone (the shared copy in the cloud is not touched). */
    static void dropSpace(Context c, String space) {
        cache.remove(space);
        prefs(c).edit().remove(key(space)).apply();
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

    /** Remove the per-partner reminder switches (logging out). */
    static void clearPartnerFlags(Context c) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (String k : prefs(c).getAll().keySet()) if (k.contains("@")) e.remove(k);
        e.apply();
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
