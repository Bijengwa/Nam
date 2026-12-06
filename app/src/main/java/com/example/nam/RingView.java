package com.example.nam;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.core.content.ContextCompat;

/** The cycle ring: period arc, fertile arc, ovulation dot and a marker for today. */
public class RingView extends View {
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint per = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fer = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private CycleLogic.Result r;
    private float progress = 1f;

    public RingView(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        for (Paint p : new Paint[]{base, per, fer}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(14 * d);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        base.setColor(ContextCompat.getColor(c, R.color.field));
        per.setColor(ContextCompat.getColor(c, R.color.berry));
        fer.setColor(ContextCompat.getColor(c, R.color.lav));
        dot.setColor(ContextCompat.getColor(c, R.color.lav_ink));
        markFill.setColor(ContextCompat.getColor(c, R.color.card));
        markLine.setColor(ContextCompat.getColor(c, R.color.ink));
        markLine.setStyle(Paint.Style.STROKE);
        markLine.setStrokeWidth(4 * d);
    }

    public void setResult(CycleLogic.Result result) {
        r = result;
        progress = 0f;
        animate().cancel();
        // Small grow-in of the arcs when the screen opens.
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(700);
        a.addUpdateListener(v -> { progress = (float) v.getAnimatedValue(); invalidate(); });
        a.start();
    }

    @Override
    protected void onMeasure(int w, int h) {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        // at most 280 dp; on short screens a bit over a third of the height (never under 250 dp, so the text inside fits)
        int size = Math.min(MeasureSpec.getSize(w), Math.min((int) (280 * m.density), (int) (Math.max(250, getResources().getConfiguration().screenHeightDp * 0.36f) * m.density)));
        setMeasuredDimension(size, size);
    }

    private float angle(float day, int len) {
        return day / len * 360f - 90f;
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float pad = 22 * d;
        box.set(pad, pad, getWidth() - pad, getHeight() - pad);
        c.drawArc(box, 0, 360, false, base);
        if (r == null || !r.hasData()) return;
        int L = r.cycleEst;
        int pl = r.inPeriod ? Math.max(r.cycleDay, 1) : (r.last.len > 0 ? r.last.len : r.avgPeriod);
        float pEnd = Math.min(pl, L) - 0.2f;
        if (pEnd > 0.2f) c.drawArc(box, angle(0.2f, L), (pEnd - 0.2f) / L * 360f * progress, false, per);
        int o = L - 14;
        float fs = Math.max(o - 5, 0) + 0.2f, fe = Math.min(o + 2, L) - 0.2f;
        if (fe > fs) c.drawArc(box, angle(fs, L), (fe - fs) / L * 360f * progress, false, fer);
        float rad = box.width() / 2f, cx = box.centerX(), cy = box.centerY();
        double oa = Math.toRadians(angle(o + 0.5f, L));
        c.drawCircle(cx + (float) (rad * Math.cos(oa)), cy + (float) (rad * Math.sin(oa)), 5 * d, dot);
        double ma = Math.toRadians(angle((Math.min(r.cycleDay, L) - 0.5f) * progress, L));
        float mx = cx + (float) (rad * Math.cos(ma)), my = cy + (float) (rad * Math.sin(ma));
        c.drawCircle(mx, my, 13 * d, markFill);
        c.drawCircle(mx, my, 13 * d, markLine);
    }
}
