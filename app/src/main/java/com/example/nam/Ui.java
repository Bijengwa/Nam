package com.example.nam;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;

/**
 * The look of the app in one place, in the spirit of iOS: grouped inset cards on a grey
 * background, large titles, hairline separators, one accent colour. Spacing follows an 8 dp grid.
 */
public final class Ui {
    public static final int GAP = 8;        // the grid unit, in dp
    public static final int SIDE = 16;      // screen and row side padding
    public static final int RADIUS = 12;    // card corners
    public static final int ROW_MIN = 48;   // smallest tap target

    private Ui() {}

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    public static int color(Context c, @ColorRes int id) { return ContextCompat.getColor(c, id); }

    // ---------- text ----------
    public static final int REGULAR = 0, MEDIUM = 1, BOLD = 2;

    public static TextView text(Context c, CharSequence s, float sp, @ColorRes int col, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(c, col));
        t.setTypeface(weight == BOLD ? Typeface.create("sans-serif", Typeface.BOLD)
                : weight == MEDIUM ? Typeface.create("sans-serif-medium", Typeface.NORMAL)
                : Typeface.create("sans-serif", Typeface.NORMAL));
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    /** The big screen title (34 sp, like iOS large titles). */
    public static TextView largeTitle(Context c, String s) {
        TextView t = text(c, s, 34, R.color.ink, BOLD);
        t.setLetterSpacing(-0.01f);
        t.setPadding(dp(c, 4), dp(c, GAP), 0, dp(c, GAP * 2));
        androidx.core.view.ViewCompat.setAccessibilityHeading(t, true);
        return t;
    }

    /** Small grey caps line above the big title, e.g. the date. */
    public static TextView eyebrow(Context c, String s) {
        TextView t = text(c, s.toUpperCase(java.util.Locale.ENGLISH), 13, R.color.mute, MEDIUM);
        t.setLetterSpacing(0.04f);
        t.setPadding(dp(c, 4), dp(c, GAP * 2), 0, 0);
        return t;
    }

    /** Section header above a group. */
    public static TextView header(Context c, String s) {
        TextView t = text(c, s.toUpperCase(java.util.Locale.ENGLISH), 13, R.color.mute, REGULAR);
        t.setLetterSpacing(0.04f);
        t.setPadding(dp(c, SIDE), dp(c, GAP * 3), dp(c, SIDE), dp(c, GAP));
        androidx.core.view.ViewCompat.setAccessibilityHeading(t, true);
        return t;
    }

    /** Grey note below a group. */
    public static TextView footer(Context c, String s) {
        TextView t = text(c, s, 13, R.color.mute, REGULAR);
        t.setPadding(dp(c, SIDE), dp(c, GAP), dp(c, SIDE), 0);
        return t;
    }

    // ---------- shapes ----------
    public static GradientDrawable rounded(Context c, @ColorRes int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color(c, fill));
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** A free-form card (white on grey, no border). */
    public static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setBackground(rounded(c, R.color.card, RADIUS + 4));
        l.setPadding(dp(c, SIDE), dp(c, SIDE), dp(c, SIDE), dp(c, SIDE));
        return l;
    }

    /** An inset grouped list like iOS Settings. Add rows with {@link #add}. */
    public static LinearLayout group(Context c) {
        LinearLayout l = column(c);
        l.setBackground(rounded(c, R.color.card, RADIUS));
        l.setClipToOutline(true);
        return l;
    }

    /** Adds a row to a group, with a hairline separator between rows (inset like iOS). */
    public static void add(LinearLayout group, View row) {
        Context c = group.getContext();
        if (group.getChildCount() > 0) {
            View line = new View(c);
            line.setBackgroundColor(color(c, R.color.line));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.5f)));
            p.setMarginStart(dp(c, SIDE));
            group.addView(line, p);
        }
        group.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** One list row: title on the left, optional value on the right, optional chevron. */
    public static LinearLayout row(Context c, CharSequence title, CharSequence value, boolean chevron) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, ROW_MIN + 4));
        r.setPadding(dp(c, SIDE), dp(c, GAP + 4), dp(c, SIDE), dp(c, GAP + 4));
        TextView t = text(c, title, 17, R.color.ink, REGULAR);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) {
            TextView v = text(c, value, 17, R.color.mute, REGULAR);
            v.setGravity(Gravity.END);
            v.setPadding(dp(c, GAP), 0, 0, 0);
            r.addView(v);
        }
        if (chevron) r.addView(chevron(c));
        return r;
    }

    /** A row whose whole text is an action, in the accent (or danger) colour. */
    public static LinearLayout actionRow(Context c, CharSequence title, @ColorRes int col) {
        LinearLayout r = row(c, title, null, false);
        ((TextView) r.getChildAt(0)).setTextColor(color(c, col));
        return r;
    }

    public static TextView chevron(Context c) {
        TextView ch = text(c, "›", 22, R.color.mute, REGULAR);
        ch.setPadding(dp(c, GAP), 0, 0, dp(c, 2));
        ch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return ch;
    }

    /** Makes a view respond to taps with the system ripple. */
    public static void tappable(View v, View.OnClickListener l) {
        TypedValue tv = new TypedValue();
        v.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        Drawable d = ContextCompat.getDrawable(v.getContext(), tv.resourceId);
        v.setForeground(d);
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(l);
    }

    /** Centered grey text for an empty list. */
    public static View empty(Context c, String s) {
        TextView t = text(c, s, 15, R.color.mute, REGULAR);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, SIDE + 8), dp(c, GAP * 3), dp(c, SIDE + 8), dp(c, GAP * 3));
        return t;
    }

    /** Small rounded label, e.g. "Fertile window". */
    public static TextView pill(Context c, String s, @ColorRes int bg, @ColorRes int fg) {
        TextView t = text(c, s, 12, fg, MEDIUM);
        t.setBackground(rounded(c, bg, 10));
        t.setPadding(dp(c, GAP), dp(c, 3), dp(c, GAP), dp(c, 3));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    // ---------- controls ----------
    /** The main action: filled accent, 52 dp tall, 14 dp corners. */
    public static MaterialButton filled(Context c, String s) {
        MaterialButton b = new MaterialButton(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setMinHeight(dp(c, 52));
        b.setCornerRadius(dp(c, 14));
        b.setBackgroundTintList(ColorStateList.valueOf(color(c, R.color.accent_fill)));
        b.setTextColor(color(c, R.color.white));
        b.setElevation(0);
        b.setStateListAnimator(null);
        return b;
    }

    /** A secondary action: soft grey fill, accent text. */
    public static MaterialButton tonal(Context c, String s) {
        MaterialButton b = filled(c, s);
        b.setBackgroundTintList(ColorStateList.valueOf(color(c, R.color.field)));
        b.setTextColor(color(c, R.color.berry));
        return b;
    }

    /** Text-only action. */
    public static MaterialButton plain(Context c, String s, @ColorRes int col) {
        MaterialButton b = new MaterialButton(c, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setMinHeight(dp(c, ROW_MIN));
        b.setTextColor(color(c, col));
        return b;
    }

    public static EditText input(Context c, String hint, int type) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextSize(17);
        e.setTextColor(color(c, R.color.ink));
        e.setHintTextColor(color(c, R.color.mute));
        e.setBackground(rounded(c, R.color.card, RADIUS));
        e.setPadding(dp(c, SIDE), dp(c, GAP + 6), dp(c, SIDE), dp(c, GAP + 6));
        e.setMinHeight(dp(c, ROW_MIN + 4));
        return e;
    }

    public static LinearLayout.LayoutParams lp(Context c, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }
}
