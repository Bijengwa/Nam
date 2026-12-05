package com.example.nam;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatActivity;

/** First screen: a short splash with only the round mark, then the word screen. */
public class SplashActivity extends AppCompatActivity {
    private static final long SHOW_MS = 1200;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable next = this::goOn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_splash);
        handler.postDelayed(next, SHOW_MS);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(next);
    }

    private void goOn() {
        // The word screen sends the person straight on when the app is already unlocked.
        startActivity(new Intent(this, LockActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
}
