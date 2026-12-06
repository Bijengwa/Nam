package com.example.nam;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;

import java.util.Calendar;
import java.util.Map;

/** A drawn month grid (Monday first). Tap a day to choose it. */
public class MonthView extends View {
    public interface OnDay { void onDay(int day); }

    private static final String[] WEEK = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int cBerry, cInk, cMute, cWhite, cLavInk, cDanger, cDangerBg, cDangerInk, cCautionBg, cCautionInk, cSafeBg, cSafeInk;
    private final float dp;

    private int firstCell, month, today, selected = AppData.NONE;
    private CycleLogic.Result r;
    private Map<Integer, DayLog> logs;
    private Map<Integer, Integer> intimNights;
    private final Path heart = new Path();
    private OnDay listener;

    public MonthView(Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        cBerry = ContextCompat.getColor(c, R.color.berry);
        cInk = ContextCompat.getColor(c, R.color.ink);
        cMute = ContextCompat.getColor(c, R.color.mute);
        cLavInk = ContextCompat.getColor(c, R.color.lav_ink);
        cDanger = ContextCompat.getColor(c, R.color.danger);
        cDangerBg = ContextCompat.getColor(c, R.color.danger_bg);
        cDangerInk = ContextCompat.getColor(c, R.color.danger_ink);
        cCautionBg = ContextCompat.getColor(c, R.color.caution_bg);
        cCautionInk = ContextCompat.getColor(c, R.color.caution_ink);
        cSafeBg = ContextCompat.getColor(c, R.color.safe_bg);
        cSafeInk = ContextCompat.getColor(c, R.color.safe_ink);
        cWhite = ContextCompat.getColor(c, R.color.white);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
        head.setTextAlign(Paint.Align.CENTER);
        head.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
        head.setColor(cMute);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * dp);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(2 * dp);
        dash.setColor(cBerry);
        dash.setPathEffect(new DashPathEffect(new float[]{5 * dp, 4 * dp}, 0));
        setClickable(true);
    }

    /** firstOfMonth: the day number of the 1st of the month to show. */
    public void show(int firstOfMonth, CycleLogic.Result result, Map<Integer, DayLog> dayLogs, Map<Integer, Integer> intim, int t, int sel) {
        Calendar cal = CycleLogic.cal(firstOfMonth);
        month = cal.get(Calendar.MONTH);
        int dow = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Monday = 0
        firstCell = firstOfMonth - dow;
        r = result;
        logs = dayLogs;
        intimNights = intim;
        today = t;
        selected = sel;
        invalidate();
    }

    public void setOnDay(OnDay l) { listener = l; }

    private float headH() { return 26 * dp; }

    @Override
    protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, (int) (headH() + width / 7f * 6));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (r == null) return;
        float cw = getWidth() / 7f;
        for (int i = 0; i < 7; i++) c.drawText(WEEK[i], cw * i + cw / 2, 17 * dp, head);
        float rad = cw / 2 - 4 * dp;
        for (int i = 0; i < 42; i++) {
            int day = firstCell + i;
            float cx = cw * (i % 7) + cw / 2, cy = headH() + cw * (i / 7) + cw / 2;
            boolean inMonth = CycleLogic.cal(day).get(Calendar.MONTH) == month;
            CycleLogic.Kind kind = r.kindOf(day);
            boolean isP = kind == CycleLogic.Kind.PERIOD;
            int alpha = inMonth ? 255 : 90;
            int color = cInk;
            txt.setTypeface(Typeface.DEFAULT);
            switch (kind) {
                case PERIOD:
                    fill.setColor(cBerry); fill.setAlpha(alpha);
                    c.drawCircle(cx, cy, rad, fill);
                    color = cWhite;
                    txt.setTypeface(Typeface.DEFAULT_BOLD);
                    break;
                case EXPECTED:
                    dash.setAlpha(alpha);
                    c.drawCircle(cx, cy, rad - dp, dash);
                    color = cBerry;
                    break;
                case OVULATION:
                    fill.setColor(cDanger); fill.setAlpha(alpha);
                    c.drawCircle(cx, cy, rad, fill);
                    color = cWhite;
                    txt.setTypeface(Typeface.DEFAULT_BOLD);
                    break;
                case DANGER:
                    fill.setColor(cDangerBg); fill.setAlpha(alpha);
                    c.drawCircle(cx, cy, rad, fill);
                    color = cDangerInk;
                    txt.setTypeface(Typeface.DEFAULT_BOLD);
                    break;
                case CAUTION:
                    fill.setColor(cCautionBg); fill.setAlpha(alpha);
                    c.drawCircle(cx, cy, rad, fill);
                    color = cCautionInk;
                    break;
                case SAFE:
                    fill.setColor(cSafeBg); fill.setAlpha(alpha);
                    c.drawCircle(cx, cy, rad, fill);
                    color = cSafeInk;
                    break;
                default:
                    break;
            }
            if (day == today) {
                ring.setColor(cInk); ring.setAlpha(255);
                c.drawCircle(cx, cy, rad + 1.5f * dp, ring);
            }
            if (day == selected) {
                ring.setColor(cLavInk); ring.setAlpha(255);
                ring.setStrokeWidth(3.5f * dp);
                c.drawCircle(cx, cy, rad + 2 * dp, ring);
                ring.setStrokeWidth(2.5f * dp);
            }
            txt.setColor(color);
            txt.setAlpha(alpha);
            c.drawText(String.valueOf(CycleLogic.cal(day).get(Calendar.DAY_OF_MONTH)), cx, cy + txt.getTextSize() / 3, txt);
            if (logs != null && logs.containsKey(day)) {
                fill.setColor(color); fill.setAlpha(alpha);
                c.drawCircle(cx, cy + rad * 0.62f, 2.5f * dp, fill);
            }
            Integer times = intimNights == null ? null : intimNights.get(day);
            if (times != null) {
                // a tiny heart in the top-right corner of the night's day; with several times, the number too
                fill.setColor(isP ? cWhite : cBerry); fill.setAlpha(alpha);
                drawHeart(c, cx + rad * 0.72f, cy - rad * 0.62f, 2.6f * dp);
                if (times > 1) {
                    float old = txt.getTextSize();
                    txt.setTextSize(9 * getResources().getDisplayMetrics().scaledDensity);
                    txt.setColor(isP ? cWhite : cBerry);
                    txt.setAlpha(alpha);
                    txt.setFakeBoldText(true);
                    c.drawText(String.valueOf(times), cx - rad * 0.72f, cy - rad * 0.38f, txt);
                    txt.setFakeBoldText(false);
                    txt.setTextSize(old);
                }
            }
        }
    }

    private void drawHeart(Canvas c, float cx, float cy, float s) {
        heart.reset();
        heart.moveTo(cx, cy + s);
        heart.cubicTo(cx - 2 * s, cy - 0.2f * s, cx - 0.8f * s, cy - 1.6f * s, cx, cy - 0.5f * s);
        heart.cubicTo(cx + 0.8f * s, cy - 1.6f * s, cx + 2 * s, cy - 0.2f * s, cx, cy + s);
        heart.close();
        c.drawPath(heart, fill);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP && e.getY() > headH()) {
            float cw = getWidth() / 7f;
            int col = Math.min(6, (int) (e.getX() / cw)), row = Math.min(5, (int) ((e.getY() - headH()) / cw));
            if (listener != null) listener.onDay(firstCell + row * 7 + col);
            performClick();
            return true;
        }
        return e.getAction() == MotionEvent.ACTION_DOWN || super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() { return super.performClick(); }
}
