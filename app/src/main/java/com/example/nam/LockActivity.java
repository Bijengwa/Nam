package com.example.nam;

import android.animation.ArgbEvaluator;
import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Animatable;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.method.PasswordTransformationMethod;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.AnimationUtils;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Second screen (after the splash). Shows one line and a word box.
 * First time: the person chooses the secret word. After that: the app opens only with that word.
 * A wrong word only shakes the box (and the person icon flashes red), so nobody learns what the screen wants.
 *
 * Motion (all skipped when the phone's "Remove animations" is on): the backdrop's bars rise and breathe and
 * its ribbons slide in, the logo card scales in with a shimmer, the person icon pulses when the box gets
 * focus, the eye icon morphs open and closed, the arrow nudges and slides out when pressed, and a right
 * word turns the arrow into a check mark before the app opens.
 */
public class LockActivity extends AppCompatActivity {
    /** Set to true to open in "change the word" mode from settings. */
    public static final String EXTRA_CHANGE = "change";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean setup;
    private boolean change;
    private boolean animated;
    private boolean ready;        // the screen is built (not left straight away for the app)
    private boolean busy;         // a right word was given: the check mark is showing
    private boolean wordShown;
    private EditText word, word2;
    private TextView msg;
    private View go, goCircle, logoCard, shimmer;
    private ImageView arrow, person, person2, eye;
    private LockBackdrop backdrop;
    private CountDownTimer waitTimer;
    private ObjectAnimator breatheAnim, nudgeAnim;
    private final Runnable shimmerLoop = new Runnable() {
        @Override public void run() {
            sweep();
            handler.postDelayed(this, 7000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        androidx.activity.EdgeToEdge.enable(this, SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        Store.protectScreen(this);
        setContentView(R.layout.activity_lock);
        View scroll = findViewById(R.id.lockScroll);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.lockRoot), (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            scroll.setPadding(b.left, b.top, b.right, b.bottom);
            return insets;
        });
        word = findViewById(R.id.word);
        word2 = findViewById(R.id.word2);
        msg = findViewById(R.id.lockMsg);
        go = findViewById(R.id.lockGo);
        goCircle = findViewById(R.id.lockGoCircle);
        arrow = findViewById(R.id.lockArrow);
        person = findViewById(R.id.personIcon);
        person2 = findViewById(R.id.personIcon2);
        eye = findViewById(R.id.eyeToggle);
        logoCard = findViewById(R.id.logoCard);
        shimmer = findViewById(R.id.logoShimmer);
        backdrop = findViewById(R.id.lockBackdrop);
        animated = Motion.enabled(this);
        logoCard.setClipToOutline(true);
        goCircle.setClipToOutline(true);

        change = getIntent().getBooleanExtra(EXTRA_CHANGE, false);
        setup = change || !Store.hasWord(this);
        if (!setup && Store.unlocked) { openApp(); return; }
        ready = true;

        TextView line = findViewById(R.id.lockLine);
        if (setup) {
            TextView sub = findViewById(R.id.lockSub);
            line.setText(change ? R.string.setup_title_change : R.string.setup_title);
            sub.setText(R.string.setup_sub);
            sub.setVisibility(View.VISIBLE);
            word.setHint(R.string.setup_hint);
            findViewById(R.id.word2Box).setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.lockGoText)).setText(R.string.setup_go);
            go.setContentDescription(getString(R.string.setup_go));
        } else {
            // the same line as in strings.xml, shown on three lines
            String full = getString(R.string.lock_line);
            line.setText(threeLines(full));
            line.setContentDescription(full);
        }

        go.setOnClickListener(v -> submit());
        go.setOnTouchListener(this::pressArrow);
        TextView.OnEditorActionListener done = (v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_DONE) { submit(); return true; }
            return false;
        };
        word.setOnEditorActionListener(done);
        word2.setOnEditorActionListener(done);
        word.setOnFocusChangeListener((v, focus) -> { if (focus) pulse(person); });
        word2.setOnFocusChangeListener((v, focus) -> { if (focus) pulse(person2); });
        eye.setOnClickListener(v -> toggleWord());

        View root = findViewById(R.id.lockRoot);
        root.getViewTreeObserver().addOnGlobalLayoutListener(this::syncHeader);
        root.getViewTreeObserver().addOnScrollChangedListener(this::syncHeader);

        if (!setup) startWait();
        if (animated) playEntry();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Store.screenStarted();
        if (ready && animated) startIdle();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopIdle();
        Store.screenStopped(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (waitTimer != null) waitTimer.cancel();
        handler.removeCallbacksAndMessages(null);
    }

    // =================== text ===================
    /** "Hayakuhusu, kama yanakuhusu tunaongelea nini!?" becomes three lines: after the comma, and before the last two words. */
    static String threeLines(String full) {
        int c = full.indexOf(", ");
        if (c < 0) return full;
        String head = full.substring(0, c + 1), rest = full.substring(c + 2);
        int last = rest.lastIndexOf(' ');
        int cut = last > 0 ? rest.lastIndexOf(' ', last - 1) : -1;
        if (cut <= 0) return head + "\n" + rest;
        return head + "\n" + rest.substring(0, cut) + "\n" + rest.substring(cut + 1);
    }

    private String text(EditText e) {
        Editable t = e.getText();
        return t == null ? "" : t.toString();
    }

    // =================== waiting after wrong words ===================
    private void setGoEnabled(boolean on) {
        go.setEnabled(on);
        go.setAlpha(on ? 1f : 0.55f);
    }

    /** After too many wrong words the box stays shut for a while. */
    private void startWait() {
        long ms = Store.waitMs(this);
        if (waitTimer != null) { waitTimer.cancel(); waitTimer = null; }
        if (ms <= 0) { setGoEnabled(true); word.setEnabled(true); msg.setText(""); return; }
        setGoEnabled(false);
        word.setEnabled(false);
        waitTimer = new CountDownTimer(ms, 1000) {
            @Override public void onTick(long left) { msg.setText(getString(R.string.lock_wait, (int) Math.ceil(left / 1000.0))); }
            @Override public void onFinish() { startWait(); }
        }.start();
    }

    // =================== submit ===================
    private void submit() {
        if (busy) return;
        String w = text(word);
        if (setup) {
            if (Store.normal(w).length() < 3) { msg.setText(R.string.setup_short); wrong(); return; }
            if (!Store.normal(w).equals(Store.normal(text(word2)))) { msg.setText(R.string.setup_nomatch); wrong(); return; }
            Store.setWord(this, w);
            Store.unlocked = true;
            succeed(() -> { if (change) finish(); else openApp(); });
            return;
        }
        if (Store.waitMs(this) > 0) { startWait(); return; }
        if (Store.checkWord(this, w)) {
            Store.rightWord(this);
            Store.unlocked = true;
            succeed(this::openApp);
        } else {
            Store.wrongWord(this);
            word.setText("");
            wrong();
            startWait();
        }
    }

    private void openApp() {
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    // =================== feedback ===================
    /** Wrong word: the box shakes and the person icon turns red for a moment. */
    private void wrong() {
        int red = ContextCompat.getColor(this, R.color.lock_wrong);
        flash(person, red);
        if (setup) flash(person2, red);
        if (animated) findViewById(R.id.wordBox).startAnimation(AnimationUtils.loadAnimation(this, R.anim.shake));
    }

    private void flash(ImageView icon, int red) {
        icon.setColorFilter(red, PorterDuff.Mode.SRC_IN);
        if (animated) {
            ValueAnimator back = ValueAnimator.ofObject(new ArgbEvaluator(), red, Color.WHITE);
            back.setStartDelay(350);
            back.setDuration(700);
            back.addUpdateListener(a -> icon.setColorFilter((int) a.getAnimatedValue(), PorterDuff.Mode.SRC_IN));
            back.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) { icon.clearColorFilter(); }
            });
            back.start();
        } else {
            handler.postDelayed(icon::clearColorFilter, 900);
        }
    }

    /** Right word: the arrow turns into a check mark, then the app opens. */
    private void succeed(Runnable next) {
        if (!animated) { next.run(); return; }
        busy = true;
        stopIdle();
        arrow.animate().cancel();
        arrow.setTranslationX(0);
        arrow.setAlpha(1f);
        arrow.setImageResource(R.drawable.avd_arrow_to_check);
        if (arrow.getDrawable() instanceof Animatable) ((Animatable) arrow.getDrawable()).start();
        goCircle.animate().scaleX(1.14f).scaleY(1.14f).setDuration(170)
                .withEndAction(() -> goCircle.animate().scaleX(1f).scaleY(1f).setDuration(220).start()).start();
        handler.postDelayed(next, 560);
    }

    // =================== small icon animations ===================
    private void pulse(ImageView icon) {
        if (!animated) return;
        icon.setImageResource(R.drawable.avd_person_pulse);
        if (icon.getDrawable() instanceof Animatable) ((Animatable) icon.getDrawable()).start();
    }

    /** The eye icon morphs open (word visible) or closed (hidden). */
    private void toggleWord() {
        wordShown = !wordShown;
        for (EditText e : new EditText[]{word, word2}) {
            int sel = e.getSelectionEnd();
            e.setTransformationMethod(wordShown ? null : PasswordTransformationMethod.getInstance());
            if (sel >= 0) e.setSelection(sel);
        }
        eye.setContentDescription(getString(wordShown ? R.string.lock_hide_word : R.string.lock_show_word));
        if (animated) {
            eye.setImageResource(wordShown ? R.drawable.avd_eye_open : R.drawable.avd_eye_close);
            if (eye.getDrawable() instanceof Animatable) ((Animatable) eye.getDrawable()).start();
        } else {
            eye.setImageResource(wordShown ? R.drawable.ic_eye_open : R.drawable.ic_eye_closed);
        }
    }

    /** The arrow slides out when the button is pressed and back in when it is let go. */
    private boolean pressArrow(View v, MotionEvent e) {
        if (!animated || busy || !v.isEnabled()) return false;
        float far = Ui.dp(this, 26);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (nudgeAnim != null) nudgeAnim.cancel();
                arrow.animate().translationX(far).alpha(0f).setDuration(120).start();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                arrow.setTranslationX(-far);
                arrow.animate().translationX(0f).alpha(1f).setDuration(200).withEndAction(this::startNudge).start();
                if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                break;
            default:
                break;
        }
        return e.getActionMasked() == MotionEvent.ACTION_UP; // the click was sent above
    }

    // =================== entry and idle motion ===================
    private void playEntry() {
        backdrop.setEnter(0f);
        ObjectAnimator.ofFloat(backdrop, "enter", 0f, 1f).setDuration(1300).start();

        logoCard.setAlpha(0f);
        logoCard.setScaleX(0.8f);
        logoCard.setScaleY(0.8f);
        logoCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(80).setDuration(560)
                .setInterpolator(new OvershootInterpolator(1.1f)).start();
        handler.postDelayed(this::sweep, 700);

        // the body comes up one piece after another
        int[] ids = {R.id.lockAccent, R.id.lockLine, R.id.lockSub, R.id.wordBox, R.id.word2Box, R.id.lockMsg, R.id.lockGo};
        int n = 0;
        for (int id : ids) {
            View v = findViewById(id);
            if (v.getVisibility() != View.VISIBLE) continue;
            float keep = v.getAlpha();
            v.setAlpha(0f);
            v.setTranslationY(Ui.dp(this, 18));
            v.animate().alpha(keep).translationY(0f).setStartDelay(220 + 75L * n++).setDuration(430)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private void sweep() {
        if (!animated || shimmer == null) return;
        float from = -Ui.dp(this, 50), to = Ui.dp(this, 130);
        shimmer.setTranslationX(from);
        shimmer.animate().translationX(to).setDuration(750).setInterpolator(new AccelerateDecelerateInterpolator()).start();
    }

    private void startIdle() {
        if (breatheAnim == null) {
            breatheAnim = ObjectAnimator.ofFloat(backdrop, "breathe", 0f, 1f);
            breatheAnim.setDuration(3200);
            breatheAnim.setRepeatCount(ValueAnimator.INFINITE);
            breatheAnim.setRepeatMode(ValueAnimator.REVERSE);
            breatheAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        }
        if (!breatheAnim.isStarted()) breatheAnim.start();
        startNudge();
        handler.removeCallbacks(shimmerLoop);
        handler.postDelayed(shimmerLoop, 7000);
    }

    /** The arrow leans right now and then (a pause, a small push, back). */
    private void startNudge() {
        if (!animated || busy || !ready) return;
        if (nudgeAnim == null) {
            float d = Ui.dp(this, 5);
            nudgeAnim = ObjectAnimator.ofPropertyValuesHolder(arrow, PropertyValuesHolder.ofKeyframe("translationX",
                    Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(0.55f, 0f), Keyframe.ofFloat(0.75f, d), Keyframe.ofFloat(1f, 0f)));
            nudgeAnim.setDuration(2400);
            nudgeAnim.setRepeatCount(ValueAnimator.INFINITE);
        }
        if (!nudgeAnim.isStarted()) nudgeAnim.start();
    }

    private void stopIdle() {
        handler.removeCallbacks(shimmerLoop);
        if (breatheAnim != null) breatheAnim.cancel();
        if (nudgeAnim != null) nudgeAnim.cancel();
        if (arrow != null && !busy) arrow.setTranslationX(0f);
    }

    /** Tell the backdrop where the header ends, so the gold ribbon follows it. */
    private void syncHeader() {
        View header = findViewById(R.id.lockHeader);
        if (header == null || backdrop == null) return;
        int[] a = new int[2], b = new int[2];
        header.getLocationInWindow(a);
        backdrop.getLocationInWindow(b);
        backdrop.setHeaderY(a[1] - b[1] + header.getHeight());
    }
}
