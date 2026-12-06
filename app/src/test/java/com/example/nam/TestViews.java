package com.example.nam;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.robolectric.Robolectric;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** Small helpers for the screen tests: open the app, switch tabs, find views by their text. */
final class TestViews {
    private TestViews() {}

    static MainActivity open() {
        Store.unlocked = true;
        return Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    static ViewGroup tab(MainActivity a, int id) {
        ((BottomNavigationView) a.findViewById(R.id.nav)).setSelectedItemId(id);
        ShadowLooper.idleMainLooper();
        return a.findViewById(R.id.content);
    }

    static ViewGroup content(MainActivity a) { return a.findViewById(R.id.content); }

    /** The first TextView whose text is exactly {@code text}, or null. */
    static View find(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }

    /** The first TextView whose text contains {@code part}, or null. */
    static View findPart(View v, String part) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(part)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = findPart(((ViewGroup) v).getChildAt(i), part);
            if (f != null) return f;
        }
        return null;
    }

    static List<String> texts(View v) {
        List<String> out = new ArrayList<>();
        collect(v, out);
        return out;
    }

    private static void collect(View v, List<String> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) out.add(((TextView) v).getText().toString());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), out);
    }

    /** Clicks the nearest clickable view holding this text (the row, not the label). */
    static void tap(View root, String text) {
        View v = find(root, text);
        if (v == null) throw new AssertionError("not on screen: " + text + "\n" + texts(root));
        while (v != null && !v.isClickable()) v = (View) v.getParent();
        if (v == null) throw new AssertionError("nothing clickable around: " + text);
        v.performClick();
        ShadowLooper.idleMainLooper();
    }

    static View sheet() {
        Dialog d = ShadowDialog.getLatestDialog();
        if (d == null || !d.isShowing()) throw new AssertionError("no sheet open");
        return d.getWindow().getDecorView();
    }
}
