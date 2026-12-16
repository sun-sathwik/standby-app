package com.sath.standby;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewParent;

/** One widget with a Timer / Stopwatch switch at the top. The timer is set with iPhone-style wheels. */
final class TimerCard extends Card {
    private static final int[] SIZES = {24, 60, 60};
    private static final String[] UNITS = {"hours", "min", "sec"};

    // wheel positions in rows (fractional while moving); value = position rounded, wrapped
    private final float[] pos = new float[3];
    private final ValueAnimator[] wheelAnim = new ValueAnimator[3];
    private final int[] lastTick = new int[3];
    private final RectF picker = new RectF();
    private float rowH;
    private int dragCol = -1;
    private float lastY, downY0;
    private boolean dragMoved;
    private VelocityTracker vt;

    // animated switches: 0 = Timer, 1 = Stopwatch; 0 = wheels, 1 = countdown ring
    private float segT = -1, ringT = -1;
    private ValueAnimator segAnim, ringAnim;
    private float segTarget, ringTarget;

    TimerCard(Context c) {
        super(c);
    }

    private boolean stopwatchMode() {
        return Prefs.sp(getContext()).getBoolean("tsSw", false);
    }

    private void setMode(boolean sw) {
        Prefs.sp(getContext()).edit().putBoolean("tsSw", sw).apply();
        if (getParent() != null && getRootView() != null) getRootView().invalidate();
    }

    /** The wheels show while the timer is set but not started (or after Cancel). */
    private static boolean choosing() {
        return !Timers.run && Timers.left == Timers.dur;
    }

    @Override
    public void tick(long now, boolean sec) {
        if ((stopwatchMode() && Timers.swRun) || sec) invalidate();
    }

    /** Eases a 0..1 value toward target; returns the value to draw now. */
    private float follow(float cur, float target, boolean seg) {
        if (cur < 0 || !Motion.enabled() || getWidth() == 0) {
            if (seg) {
                if (segAnim != null) segAnim.cancel();
                segTarget = target;
            } else {
                if (ringAnim != null) ringAnim.cancel();
                ringTarget = target;
            }
            return target;
        }
        float tgt = seg ? segTarget : ringTarget;
        if (tgt != target) {
            ValueAnimator a = ValueAnimator.ofFloat(cur, target);
            a.setDuration(seg ? 240 : 320);
            a.setInterpolator(seg ? Motion.IN_OUT : Motion.OUT);
            a.addUpdateListener(an -> {
                if (seg) segT = (float) an.getAnimatedValue();
                else ringT = (float) an.getAnimatedValue();
                invalidate();
            });
            if (seg) {
                if (segAnim != null) segAnim.cancel();
                segAnim = a;
                segTarget = target;
            } else {
                if (ringAnim != null) ringAnim.cancel();
                ringAnim = a;
                ringTarget = target;
            }
            a.start();
        }
        return cur;
    }

    @Override
    void draw(Canvas c, int w, int h) {
        final Context ctx = getContext();
        long now = System.currentTimeMillis();
        float pad = Math.min(w, h) * 0.06f;
        boolean sw = stopwatchMode();
        segT = follow(segT, sw ? 1f : 0f, true);

        // Timer | Stopwatch switch: the highlight slides between the halves
        float th = Math.max(h * 0.11f, 34 * d), tw = Math.min(w - 2 * pad, th * 7.2f);
        float tl = (w - tw) / 2f, tt = pad * 0.8f, in = th * 0.08f, half = tw / 2f;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(CHIP);
        rr.set(tl, tt, tl + tw, tt + th);
        c.drawRoundRect(rr, th / 2, th / 2, p);
        float segW = half - in * 1.5f, segL = tl + in + segT * (half - in / 2f);
        p.setColor(CHIP_ON);
        rr.set(segL, tt + in, segL + segW, tt + th - in);
        c.drawRoundRect(rr, (th - 2 * in) / 2, (th - 2 * in) / 2, p);
        float ls = th * 0.42f;
        pill(c, tl + in, tt + in, tl + half - in / 2, tt + th - in, 0x00000000, "Timer",
                Motion.mix(INK, DIM, segT), ls, () -> setMode(false));
        pill(c, tl + half + in / 2, tt + in, tl + tw - in, tt + th - in, 0x00000000, "Stopwatch",
                Motion.mix(DIM, INK, segT), ls, () -> setMode(true));

        float top = tt + th + pad * 0.6f, bot = h - pad;
        if (segT > 0f && segT < 1f) {
            // crossfade the two faces while the switch moves
            int s1 = c.saveLayerAlpha(0, top, w, h, Math.round(255 * (1 - segT)));
            drawTimer(c, ctx, w, top, bot, now);
            c.restoreToCount(s1);
            int s2 = c.saveLayerAlpha(0, top, w, h, Math.round(255 * segT));
            drawStopwatch(c, ctx, w, top, bot, now);
            c.restoreToCount(s2);
        } else if (sw) {
            drawStopwatch(c, ctx, w, top, bot, now);
        } else {
            drawTimer(c, ctx, w, top, bot, now);
        }
    }

    private void drawTimer(Canvas c, final Context ctx, int w, float top, float bot, long now) {
        boolean choose = choosing();
        ringT = follow(ringT, choose ? 0f : 1f, false);
        long left = Timers.timerLeft(now);

        // bottom row: Cancel | Start / Pause / Resume
        float bh = Math.max((bot - top) * 0.17f, 40 * d), gap = w * 0.03f;
        float by = bot - bh, bw = (w - 2 * w * 0.06f - gap) / 2f, bl = w * 0.06f;
        float area0 = top, area1 = by - (bot - top) * 0.05f;

        picker.setEmpty();
        if (ringT < 1f) {
            int s = c.saveLayerAlpha(0, area0, w, area1, Math.round(255 * (1 - ringT)));
            drawWheels(c, bl, area0, w - bl, area1);
            c.restoreToCount(s);
            if (ringT == 0f) picker.set(bl, area0, w - bl, area1);
        }
        if (ringT > 0f) {
            int s = c.saveLayerAlpha(0, area0, w, area1, Math.round(255 * ringT));
            float sc = 0.94f + 0.06f * ringT, cx = w / 2f, cy = (area0 + area1) / 2f;
            c.save();
            c.scale(sc, sc, cx, cy);
            drawRing(c, cx, cy, Math.min(w * 0.36f, (area1 - area0) / 2f * 0.92f), left);
            c.restore();
            c.restoreToCount(s);
        }

        pill(c, bl, by, bl + bw, by + bh, CHIP, "Cancel", choose ? DIM : INK, bh * 0.36f,
                choose ? null : () -> Timers.resetTimer(ctx));
        boolean canStart = Timers.dur > 0;
        String go = Timers.run ? "Pause" : (choose ? "Start" : "Resume");
        int fill = Timers.run ? 0xFF4A1512 : (canStart ? 0xFF0F3D1E : CHIP);
        int fg = Timers.run ? 0xFFFF6961 : (canStart ? GREEN : DIM);
        pill(c, bl + bw + gap, by, w - bl, by + bh, fill, go, fg, bh * 0.36f,
                canStart || Timers.run ? () -> Timers.toggleTimer(ctx) : null);
    }

    private void drawRing(Canvas c, float rx, float ry, float r, long left) {
        float frac = Timers.dur > 0 ? Math.min(1f, left / (float) Timers.dur) : 0;
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.08f);
        p.setColor(CHIP);
        c.drawCircle(rx, ry, r, p);
        p.setColor(acc());
        rr.set(rx - r, ry - r, rx + r, ry + r);
        if (frac > 0) c.drawArc(rr, -90, 360f * frac, false, p);
        String ts = Fmt.dur(left);
        float fs = fit(ts, r * 0.5f, r * 1.5f, LIGHT);
        text(c, ts, rx, ry + fs * 0.36f, fs, INK, LIGHT, Paint.Align.CENTER);
        String st = Timers.run ? "Running" : "Paused";
        text(c, st, rx, ry - fs * 0.75f, fs * 0.3f, DIM, MED, Paint.Align.CENTER);
    }

    // ---------- wheels ----------

    private int[] fromDuration() {
        long s = Timers.dur / 1000;
        return new int[]{(int) (s / 3600), (int) (s / 60 % 60), (int) (s % 60)};
    }

    private static int wrap(int v, int n) {
        return ((v % n) + n) % n;
    }

    private void drawWheels(Canvas c, float x0, float y0, float x1, float y1) {
        rowH = (y1 - y0) / 5f;
        float cy = (y0 + y1) / 2f, colW = (x1 - x0) / 3f;
        // keep wheels nobody is touching in step with the saved time (both timer widgets share it)
        int[] v = fromDuration();
        for (int i = 0; i < 3; i++) {
            boolean busy = i == dragCol || (wheelAnim[i] != null && wheelAnim[i].isRunning());
            if (!busy) pos[i] = v[i];
        }
        // the selection band, like iOS
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(CHIP);
        rr.set(x0, cy - rowH / 2f, x1, cy + rowH / 2f);
        c.drawRoundRect(rr, rowH * 0.28f, rowH * 0.28f, p);

        float ns = rowH * 0.6f, us = rowH * 0.32f;
        c.save();
        c.clipRect(x0, y0, x1, y1);
        for (int col = 0; col < 3; col++) {
            float numR = x0 + colW * col + colW * 0.52f; // numbers end here, unit label starts after
            int k = Math.round(pos[col]);
            for (int r = k - 3; r <= k + 3; r++) {
                float o = r - pos[col];
                double ang = o * 0.42;
                if (Math.abs(ang) >= Math.PI / 2) continue;
                float cos = (float) Math.cos(ang);
                float y = cy + (float) Math.sin(ang) * rowH / 0.42f;
                float near = Math.max(0f, 1f - Math.abs(o)); // 1 at the band, 0 a row away
                float size = ns * (0.78f + 0.22f * cos);
                int col0 = Motion.mix(DIM, INK, near);
                text(c, String.valueOf(wrap(r, SIZES[col])), numR, mid(y, size, REG), size,
                        alpha(col0, cos * cos), REG, Paint.Align.RIGHT);
            }
            text(c, UNITS[col], numR + colW * 0.07f, mid(cy, us, MED), us, INK, MED, Paint.Align.LEFT);
        }
        c.restore();
    }

    private int columnAt(float x) {
        float colW = picker.width() / 3f;
        return Math.max(0, Math.min(2, (int) ((x - picker.left) / colW)));
    }

    private void tickIfChanged(int col) {
        int v = wrap(Math.round(pos[col]), SIZES[col]);
        if (v != lastTick[col]) {
            lastTick[col] = v;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /** Glide wheel col to the whole row target, then save the time. */
    private void glide(final int col, float target, long ms) {
        if (wheelAnim[col] != null) wheelAnim[col].cancel();
        ValueAnimator a = ValueAnimator.ofFloat(pos[col], target);
        a.setDuration(ms);
        a.setInterpolator(Motion.OUT);
        a.addUpdateListener(an -> {
            pos[col] = (float) an.getAnimatedValue();
            tickIfChanged(col);
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator an) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator an) {
                if (!cancelled) commit();
            }
        });
        wheelAnim[col] = a;
        a.start();
    }

    private void commit() {
        int h = wrap(Math.round(pos[0]), 24), m = wrap(Math.round(pos[1]), 60), s = wrap(Math.round(pos[2]), 60);
        Timers.setDuration(getContext(), (h * 3600L + m * 60L + s) * 1000L);
        if (getRootView() != null) getRootView().invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN && !picker.isEmpty() && picker.contains(e.getX(), e.getY())
                && choosing() && !stopwatchMode()) {
            dragCol = columnAt(e.getX());
            if (wheelAnim[dragCol] != null) wheelAnim[dragCol].cancel();
            lastTick[dragCol] = wrap(Math.round(pos[dragCol]), SIZES[dragCol]);
            lastY = downY0 = e.getY();
            dragMoved = false;
            if (vt != null) vt.recycle();
            vt = VelocityTracker.obtain();
            vt.addMovement(e);
            ViewParent vp = getParent();
            if (vp != null) vp.requestDisallowInterceptTouchEvent(true); // vertical drags turn the wheel, not the stack
            return true;
        }
        if (dragCol < 0) return super.onTouchEvent(e);
        int col = dragCol;
        if (vt != null) vt.addMovement(e);
        switch (a) {
            case MotionEvent.ACTION_MOVE: {
                float y = e.getY();
                if (Math.abs(y - downY0) > slop) dragMoved = true;
                if (dragMoved && rowH > 0) {
                    pos[col] -= (y - lastY) / rowH;
                    tickIfChanged(col);
                    invalidate();
                }
                lastY = y;
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!dragMoved) {
                    // tap a number above or below the band to move to it
                    float o = (e.getY() - picker.centerY()) / Math.max(1f, rowH);
                    int rows = Math.round(o);
                    if (rows != 0) glide(col, Math.round(pos[col]) + rows, 260);
                } else {
                    float vel = 0;
                    if (vt != null) {
                        vt.computeCurrentVelocity(1000);
                        vel = vt.getYVelocity();
                    }
                    // let a flick coast, then land exactly on a number
                    float target = Math.round(pos[col] - vel / Math.max(1f, rowH) * 0.28f);
                    long ms = (long) Math.max(220, Math.min(900, Math.abs(target - pos[col]) * 70 + 200));
                    glide(col, target, ms);
                }
                endWheel();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                glide(col, Math.round(pos[col]), 220);
                endWheel();
                return true;
            default:
                return true;
        }
    }

    private void endWheel() {
        dragCol = -1;
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
    }

    // ---------- stopwatch ----------

    private void drawStopwatch(Canvas c, final Context ctx, int w, float top, float bot, long now) {
        String s = Fmt.sw(Timers.stopwatch(now));
        float avail = bot - top;
        float fs = fit(s, avail * 0.32f, w * 0.86f, LIGHT);
        float ty = top + avail * 0.36f;
        text(c, s, w / 2f, ty, fs, INK, LIGHT, Paint.Align.CENTER);
        float ls = Math.min(avail * 0.075f, w * 0.05f), ly = ty + ls * 1.9f;
        int n = Timers.laps.size();
        for (int i = 0; i < Math.min(3, n); i++) {
            int idx = n - 1 - i;
            text(c, "Lap " + (idx + 1), w * 0.2f, ly, ls, DIM, MED, Paint.Align.LEFT);
            text(c, Fmt.sw(Timers.laps.get(idx)), w * 0.8f, ly, ls, DIM, REG, Paint.Align.RIGHT);
            ly += ls * 1.5f;
        }
        float bh = Math.max(avail * 0.2f, 44 * d), bw = Math.min(w * 0.34f, bh * 2.6f);
        float by = bot - bh, g = w * 0.03f;
        String lap = Timers.swRun || Timers.swAcc == 0 ? "Lap" : "Reset";
        pill(c, w / 2f - g - bw, by, w / 2f - g, by + bh, CHIP, lap, INK, bh * 0.34f, () -> Timers.lapOrReset(ctx));
        pill(c, w / 2f + g, by, w / 2f + g + bw, by + bh, Timers.swRun ? 0xFF4A1512 : 0xFF0F3D1E,
                Timers.swRun ? "Stop" : "Start", Timers.swRun ? 0xFFFF6961 : GREEN, bh * 0.34f, () -> Timers.toggleStopwatch(ctx));
    }

    /** Full-screen overlay shown when the timer finishes. */
    static final class Ringing extends Card {
        Ringing(Context c) {
            super(c);
            bg = false;
        }

        @Override
        public void tick(long now, boolean sec) {
            if (getVisibility() == VISIBLE) invalidate();
        }

        @Override
        void draw(Canvas c, int w, int h) {
            final Context ctx = getContext();
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            c.drawRect(0, 0, w, h, p);
            long now = System.currentTimeMillis();
            float a = (float) (0.6 + 0.4 * Math.cos(now / 1000.0 * Math.PI * 2));
            text(c, "Timer done", w / 2f, h * 0.24f, h * 0.07f, DIM, MED, Paint.Align.CENTER);
            String s = Fmt.dur(Timers.dur);
            float fs = fit(s, h * 0.34f, w * 0.8f, THIN);
            text(c, s, w / 2f, h * 0.6f, fs, alpha(acc(), a), THIN, Paint.Align.CENTER);
            float bw = Math.max(w * 0.22f, 140 * d), bh = Math.max(h * 0.13f, 52 * d);
            pill(c, (w - bw) / 2f, h * 0.72f, (w + bw) / 2f, h * 0.72f + bh, acc(), "Stop", 0xFF000000, bh * 0.4f,
                    () -> Timers.stopRing(ctx));
        }
    }
}
