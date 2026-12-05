package com.example.nam;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

/**
 * Background of the word screen, all drawn here (no images): berry gradient, darker diagonal shapes,
 * a faint office building with rising bars behind the logo, and two gold ribbons. Two numbers drive the
 * motion: {@code enter} (0 to 1, once: bars rise one after another, ribbons slide in) and {@code breathe}
 * (0 to 1 and back, slowly, so the bars seem to breathe).
 */
public class LockBackdrop extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gold = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float dp;
    private final int top, bottom, shape, goldA, goldB, goldC;
    private float enter = 1f, breathe = 0.5f, headerY = -1f;

    public LockBackdrop(Context c) { this(c, null); }

    public LockBackdrop(Context c, AttributeSet a) {
        super(c, a);
        dp = c.getResources().getDisplayMetrics().density;
        top = ContextCompat.getColor(c, R.color.lock_top);
        bottom = ContextCompat.getColor(c, R.color.lock_bottom);
        shape = ContextCompat.getColor(c, R.color.lock_shape);
        goldA = ContextCompat.getColor(c, R.color.lock_gold_deep);
        goldB = ContextCompat.getColor(c, R.color.lock_gold_light);
        goldC = ContextCompat.getColor(c, R.color.lock_gold);
    }

    // ----- driven by ObjectAnimator ("enter", "breathe") and by the screen ("headerY")
    public void setEnter(float v) { enter = v; invalidate(); }
    public float getEnter() { return enter; }
    public void setBreathe(float v) { breathe = v; invalidate(); }
    public float getBreathe() { return breathe; }
    /** Where the header ends, in this view's own pixels: the top ribbon sweeps here. */
    public void setHeaderY(float y) { if (Math.abs(y - headerY) > 0.5f) { headerY = y; invalidate(); } }

    private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    /** 0 before {@code from}, 1 after {@code to}, eased out between. */
    private static float seg(float t, float from, float to) {
        float x = clamp((t - from) / (to - from));
        return 1 - (1 - x) * (1 - x) * (1 - x);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float hy = headerY > 0 ? headerY : 0.3f * h;

        c.drawRect(0, 0, w, h, bg);

        // darker diagonal shapes
        fill.setColor(shape);
        fill.setAlpha((int) (0x30 * seg(enter, 0f, 0.5f)));
        path.reset();
        path.moveTo(0, 0); path.lineTo(0.6f * w, 0); path.lineTo(0, 0.5f * h); path.close();
        c.drawPath(path, fill);
        path.reset();
        path.moveTo(w, 0.28f * h); path.lineTo(w, 0.78f * h); path.lineTo(0.3f * w, h); path.close();
        c.drawPath(path, fill);
        fill.setAlpha((int) (0x22 * seg(enter, 0f, 0.5f)));
        path.reset();
        path.moveTo(0, 0.62f * h); path.lineTo(0.7f * w, h); path.lineTo(0, h); path.close();
        c.drawPath(path, fill);

        drawBuilding(c, w, hy);
        drawHeaderRibbon(c, w, hy);
        drawBottom(c, w, h);
    }

    /** A modern office tower with bar-chart columns rising behind it, faint, to the right of the logo. */
    private void drawBuilding(Canvas c, int w, float hy) {
        float topY = 28 * dp, base = hy;
        float band = base - topY;
        if (band < 90 * dp) return;
        // columns behind the tower
        float[] hs = {0.42f, 0.58f, 0.78f, 0.95f};
        for (int i = 0; i < hs.length; i++) {
            float rise = seg(enter, 0.12f + 0.09f * i, 0.62f + 0.09f * i);
            float sway = 1f + 0.045f * (i % 2 == 0 ? breathe : 1f - breathe);
            float x = 0.50f * w + i * 0.082f * w, bw = 0.055f * w;
            float bh = hs[i] * band * rise * sway;
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(24);
            c.drawRoundRect(x, base - bh, x + bw, base, 4 * dp, 4 * dp, fill);
        }
        // tower and low block
        float a = seg(enter, 0.2f, 0.8f);
        float tx = 0.70f * w, tw = 0.15f * w, th = 0.88f * band * a;
        fill.setColor(0xFFFFFFFF);
        fill.setAlpha((int) (36 * a));
        c.drawRoundRect(tx, base - th, tx + tw, base, 6 * dp, 6 * dp, fill);
        float bx = tx + tw + 4 * dp, bw2 = 0.095f * w, bh2 = 0.52f * band * a;
        c.drawRoundRect(bx, base - bh2, bx + bw2, base, 5 * dp, 5 * dp, fill);
        // windows: a grid of small panes in the tower
        fill.setAlpha((int) (40 * a));
        float pw = 0.025f * w, gap = (tw - 3 * pw) / 4f;
        for (float y = base - th + 14 * dp; y < base - 12 * dp; y += 16 * dp) {
            for (int k = 0; k < 3; k++) {
                float x = tx + gap + k * (pw + gap);
                c.drawRoundRect(x, y, x + pw, y + 7 * dp, 1.5f * dp, 1.5f * dp, fill);
            }
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        bg.setShader(new LinearGradient(0, 0, w * 0.6f, h, top, bottom, Shader.TileMode.CLAMP));
        gold.setShader(new LinearGradient(0, 0, w, 0, new int[]{goldA, goldB, goldC}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
    }

    /** The sweeping gold ribbon between header and body; it slides in from the left. */
    private void drawHeaderRibbon(Canvas c, int w, float hy) {
        float slide = (1f - seg(enter, 0.2f, 0.85f)) * -1.1f * w;
        c.save();
        c.translate(slide, 0);
        ribbon(c, w, hy, 22 * dp, 255);
        ribbon(c, w, hy + 15 * dp, 8 * dp, 150);
        c.restore();
    }

    private void ribbon(Canvas c, int w, float y, float thick, int alpha) {
        path.reset();
        path.moveTo(-12 * dp, y + 6 * dp);
        path.cubicTo(0.30f * w, y + 62 * dp, 0.68f * w, y - 44 * dp, w + 12 * dp, y - 26 * dp);
        path.cubicTo(0.68f * w, y - 44 * dp + thick, 0.30f * w, y + 62 * dp + thick, -12 * dp, y + 6 * dp);
        path.close();
        gold.setAlpha(alpha);
        c.drawPath(path, gold);
    }

    /** Bar-chart silhouettes along the bottom and a second gold ribbon on the bottom edge (slides in from the right). */
    private void drawBottom(Canvas c, int w, int h) {
        float[] hs = {34, 52, 44, 70, 58, 88, 64, 80, 104};
        int n = hs.length;
        float bw = w / (n * 1.55f);
        for (int i = 0; i < n; i++) {
            float rise = seg(enter, 0.25f + 0.05f * i, 0.8f + 0.05f * i);
            float sway = 1f + 0.05f * (i % 2 == 0 ? breathe : 1f - breathe);
            float x = (i + 0.35f) * w / n;
            float bh = hs[i] * dp * rise * sway;
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(22);
            c.drawRoundRect(x, h - bh, x + bw, h + 6 * dp, 4 * dp, 4 * dp, fill);
        }
        float slide = (1f - seg(enter, 0.3f, 0.9f)) * 1.1f * w;
        c.save();
        c.translate(slide, 0);
        path.reset();
        path.moveTo(-12 * dp, h - 34 * dp);
        path.cubicTo(0.35f * w, h + 6 * dp, 0.72f * w, h - 74 * dp, w + 12 * dp, h - 30 * dp);
        path.lineTo(w + 12 * dp, h - 20 * dp);
        path.cubicTo(0.72f * w, h - 62 * dp, 0.35f * w, h + 20 * dp, -12 * dp, h - 8 * dp);
        path.close();
        gold.setAlpha(255);
        c.drawPath(path, gold);
        c.restore();
    }
}
