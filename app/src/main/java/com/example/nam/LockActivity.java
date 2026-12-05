package com.example.nam;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AnimationUtils;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

/**
 * First screen. Shows the teasing line and a word box.
 * First time: the person chooses the secret word. After that: the app opens only with that word.
 * A wrong word only shakes the box, so nobody learns what the screen wants.
 */
public class LockActivity extends AppCompatActivity {
    /** Set to true to open in "change the word" mode from settings. */
    public static final String EXTRA_CHANGE = "change";

    private boolean setup;
    private boolean change;
    private TextInputEditText word, word2;
    private TextView msg;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_lock);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.lockRoot), (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return insets;
        });
        word = findViewById(R.id.word);
        word2 = findViewById(R.id.word2);
        msg = findViewById(R.id.lockMsg);
        MaterialButton go = findViewById(R.id.lockGo);

        change = getIntent().getBooleanExtra(EXTRA_CHANGE, false);
        setup = change || !Store.hasWord(this);
        if (!setup && Store.unlocked) { openApp(); return; }

        if (setup) {
            TextView line = findViewById(R.id.lockLine);
            TextView sub = findViewById(R.id.lockSub);
            line.setText(change ? R.string.setup_title_change : R.string.setup_title);
            sub.setText(R.string.setup_sub);
            sub.setVisibility(View.VISIBLE);
            findViewById(R.id.word2Box).setVisibility(View.VISIBLE);
            go.setText(R.string.setup_go);
        }

        go.setOnClickListener(v -> submit());
        TextView.OnEditorActionListener done = (v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_DONE) { submit(); return true; }
            return false;
        };
        word.setOnEditorActionListener(done);
        word2.setOnEditorActionListener(done);
    }

    private String text(TextInputEditText e) {
        Editable t = e.getText();
        return t == null ? "" : t.toString();
    }

    private void submit() {
        String w = text(word);
        if (setup) {
            if (Store.normal(w).length() < 3) { msg.setText(R.string.setup_short); shake(); return; }
            if (!Store.normal(w).equals(Store.normal(text(word2)))) { msg.setText(R.string.setup_nomatch); shake(); return; }
            Store.setWord(this, w);
            Store.unlocked = true;
            if (change) { finish(); return; }
            openApp();
            return;
        }
        if (Store.checkWord(this, w)) {
            Store.unlocked = true;
            openApp();
        } else {
            word.setText("");
            shake();
        }
    }

    private void shake() {
        findViewById(R.id.wordBox).startAnimation(AnimationUtils.loadAnimation(this, R.anim.shake));
    }

    private void openApp() {
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
}
