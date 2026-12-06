package com.example.nam;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/** Account and sharing: sign in or create an account, then link the two phones with an invite code. */
public class AccountActivity extends AppCompatActivity {
    private ScrollView scroll;
    private boolean createMode = false;
    private boolean busy = false;
    private String error;

    @Override
    protected void onCreate(Bundle b) {
        EdgeToEdge.enable(this);
        super.onCreate(b);
        if (!Store.unlocked) { startActivity(new Intent(this, LockActivity.class)); finish(); return; }
        Store.protectScreen(this);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.color(this, R.color.bg));
        scroll.setClipToPadding(false);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return insets;
        });
        setContentView(scroll);
        render();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Store.screenStarted();
        if (isFinishing()) return;
        if (!Store.unlocked) { startActivity(new Intent(this, LockActivity.class)); finish(); return; }
        Cloud.onPartnersChanged = this::render;
        Cloud.watch(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (Cloud.onPartnersChanged != null) Cloud.onPartnersChanged = null;
        Store.screenStopped(this);
    }

    private void render() {
        LinearLayout col = Ui.column(this);
        int side = Ui.dp(this, Ui.SIDE);
        col.setPadding(side, 0, side, Ui.dp(this, Ui.GAP * 5));
        MaterialButton back = Ui.plain(this, "‹  Back", R.color.berry);
        back.setOnClickListener(v -> finish());
        LinearLayout top = new LinearLayout(this);
        top.addView(back);
        col.addView(top);
        col.addView(Ui.largeTitle(this, "Account"));

        if (!Cloud.available(this)) offline(col);
        else if (!Cloud.signedIn(this)) signIn(col);
        else signedIn(col);

        if (error != null) {
            TextView e = Ui.text(this, error, 15, R.color.danger, Ui.REGULAR);
            e.setPadding(Ui.dp(this, Ui.SIDE), Ui.dp(this, Ui.GAP * 2), Ui.dp(this, Ui.SIDE), 0);
            col.addView(e);
        }
        scroll.removeAllViews();
        scroll.addView(col);
    }

    // ---------- no Firebase in this build ----------
    private void offline(LinearLayout col) {
        LinearLayout g = Ui.group(this);
        Ui.add(g, Ui.empty(this, "Sharing is off in this build.\nThe app works on this phone only."));
        col.addView(g, Ui.lp(this, 0, Ui.GAP * 2, 0, 0));
        col.addView(Ui.footer(this, "To use two phones, the app needs a Firebase project. The steps are in docs/FIREBASE_SETUP.md in the project."));
    }

    // ---------- signed out ----------
    private void signIn(LinearLayout col) {
        col.addView(Ui.text(this, createMode ? "Create an account for this phone. Each of you uses your own account on your own phone."
                : "Sign in to share with your partner's phone.", 15, R.color.mute, Ui.REGULAR), Ui.lp(this, 0, 0, 0, Ui.GAP));
        LinearLayout g = Ui.group(this);
        EditText name = field("Your name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText email = field("Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText pass = field("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (createMode) Ui.add(g, name);
        Ui.add(g, email);
        Ui.add(g, pass);
        col.addView(g, Ui.lp(this, 0, Ui.GAP, 0, 0));

        ChipGroup roles = new ChipGroup(this);
        roles.setSingleSelection(true);
        roles.setSelectionRequired(true);
        Chip his = chip("His phone"), hers = chip("Her phone");
        his.setId(View.generateViewId());
        hers.setId(View.generateViewId());
        roles.addView(his);
        roles.addView(hers);
        his.setChecked(true);
        if (createMode) {
            col.addView(Ui.header(this, "Whose phone is this?"));
            col.addView(roles, Ui.lp(this, Ui.SIDE, 0, Ui.SIDE, 0));
            col.addView(Ui.footer(this, "His phone makes the invite code. Her phone types it in."));
        }

        MaterialButton go = Ui.filled(this, busy ? "Please wait…" : createMode ? "Create account" : "Sign in");
        go.setEnabled(!busy);
        go.setOnClickListener(v -> {
            String em = email.getText().toString().trim(), pw = pass.getText().toString(), nm = name.getText().toString().trim();
            if (em.isEmpty() || pw.isEmpty()) { show("Type your email and password."); return; }
            if (createMode && nm.isEmpty()) { show("Type your name. Your partner sees it."); return; }
            start();
            if (createMode) Cloud.signUp(this, em, pw, nm, hers.isChecked() ? Cloud.HER : Cloud.HIM, this::finished);
            else Cloud.signIn(this, em, pw, this::finished);
        });
        col.addView(go, Ui.lp(this, 0, Ui.GAP * 3, 0, 0));
        MaterialButton other = Ui.plain(this, createMode ? "I already have an account" : "Create an account", R.color.berry);
        other.setOnClickListener(v -> { createMode = !createMode; error = null; render(); });
        col.addView(other, Ui.lp(this, 0, Ui.GAP, 0, 0));
    }

    // ---------- signed in ----------
    private void signedIn(LinearLayout col) {
        String email = Cloud.user(this).getEmail();
        col.addView(Ui.header(this, "Signed in"));
        LinearLayout g = Ui.group(this);
        Ui.add(g, Ui.row(this, Cloud.name(this).isEmpty() ? "You" : Cloud.name(this), email, false));
        Ui.add(g, Ui.row(this, "This phone", Cloud.isHer(this) ? "Hers" : "His", false));
        col.addView(g);

        List<Cloud.Partner> ps = Cloud.partners(this);
        if (Cloud.isHer(this)) herSide(col, ps);
        else hisSide(col, ps);

        LinearLayout og = Ui.group(this);
        LinearLayout out = Ui.actionRow(this, "Log out", R.color.danger);
        Ui.tappable(out, v -> new MaterialAlertDialogBuilder(this).setTitle("Log out?")
                .setMessage("The shared data is removed from this phone. It stays safe in your account and comes back when you sign in again.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Log out", (d, x) -> Cloud.signOut(this, () -> { createMode = false; error = null; render(); }))
                .show());
        Ui.add(og, out);
        col.addView(og, Ui.lp(this, 0, Ui.GAP * 4, 0, 0));
    }

    private void hisSide(LinearLayout col, List<Cloud.Partner> ps) {
        col.addView(Ui.header(this, "Partners"));
        LinearLayout g = Ui.group(this);
        for (Cloud.Partner p : ps) Ui.add(g, partnerRow(p));
        LinearLayout add = Ui.actionRow(this, busy ? "Please wait…" : ps.isEmpty() ? "Invite your partner" : "Add a partner", R.color.berry);
        Ui.tappable(add, v -> {
            if (busy) return;
            start();
            Cloud.invite(this, (code, err) -> { finished(err); if (code != null) showCode(code); });
        });
        Ui.add(g, add);
        col.addView(g);
        col.addView(Ui.footer(this, "Each partner gets her own code and her own private space. She sees only what you share "
                + "with her, never anyone else. The code works for 7 days and only once. Tap a partner to unlink."));
    }

    private View partnerRow(Cloud.Partner p) {
        LinearLayout r = p.linked ? Ui.row(this, Cloud.label(p), "Linked", true)
                : Ui.row(this, "Waiting for her", Cloud.pretty(p.code), true);
        Ui.tappable(r, v -> partnerMenu(p));
        return r;
    }

    private void partnerMenu(Cloud.Partner p) {
        String[] items = p.linked ? new String[]{"Unlink"} : new String[]{"Show the code", "Cancel this invite"};
        new MaterialAlertDialogBuilder(this)
                .setTitle(p.linked ? Cloud.label(p) : "Waiting for her")
                .setItems(items, (d, i) -> {
                    if (!p.linked && i == 0) { showCode(p.code); return; }
                    confirmUnlink(p);
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void confirmUnlink(Cloud.Partner p) {
        if (!p.linked) { start(); Cloud.unlink(this, p, this::finished); return; }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Unlink " + Cloud.label(p) + "?")
                .setMessage(Cloud.isHer(this)
                        ? "Everything you shared is deleted from the cloud and from his phone. Your own periods and day logs stay on this phone. This cannot be undone."
                        : "Everything you shared with " + Cloud.label(p) + " is deleted from the cloud and from both phones. "
                                + "Export it first (History › Export) if you want a copy. This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Unlink", (d, x) -> { start(); Cloud.unlink(this, p, this::finished); })
                .show();
    }

    private void herSide(LinearLayout col, List<Cloud.Partner> ps) {
        col.addView(Ui.header(this, "Partner"));
        if (!ps.isEmpty()) {
            LinearLayout g = Ui.group(this);
            for (Cloud.Partner p : ps) Ui.add(g, partnerRow(p));
            col.addView(g);
            col.addView(Ui.footer(this, "Your phones are linked. You both see what you share. Tap to unlink."));
            return;
        }
        LinearLayout g = Ui.group(this);
        EditText code = field("Code from his phone", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        Ui.add(g, code);
        col.addView(g);
        MaterialButton go = Ui.filled(this, busy ? "Please wait…" : "Link");
        go.setEnabled(!busy);
        go.setOnClickListener(v -> { start(); Cloud.join(this, code.getText().toString(), this::finished); });
        col.addView(go, Ui.lp(this, 0, Ui.GAP * 3, 0, 0));
        col.addView(Ui.footer(this, "Ask him for the code in the app (Account › Invite your partner)."));
    }

    private void showCode(String code) {
        TextView t = Ui.text(this, Cloud.pretty(code), 30, R.color.ink, Ui.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setLetterSpacing(0.08f);
        t.setTextIsSelectable(true);
        t.setPadding(0, Ui.dp(this, Ui.GAP * 2), 0, 0);
        new MaterialAlertDialogBuilder(this)
                .setTitle("Her code")
                .setMessage("She signs in on her phone, opens Account and types this code. It works once, for 7 days.")
                .setView(t)
                .setPositiveButton("Copy", (d, x) -> {
                    ClipboardManager cm = getSystemService(ClipboardManager.class);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("code", Cloud.pretty(code)));
                    Toast.makeText(this, "Copied.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    // ---------- helpers ----------
    private EditText field(String hint, int type) {
        EditText e = Ui.input(this, hint, type);
        e.setBackground(null);
        e.setSingleLine(true);
        return e;
    }

    private Chip chip(String s) {
        Chip c = new Chip(this);
        c.setText(s);
        c.setCheckable(true);
        c.setCheckedIconVisible(false);
        return c;
    }

    private void start() { busy = true; error = null; render(); }

    private void finished(String err) {
        busy = false;
        error = err;
        if (err == null) Cloud.watch(this);
        render();
    }

    private void show(String msg) { error = msg; render(); }
}
