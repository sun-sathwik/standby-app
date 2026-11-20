package com.sath.standby;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

/** One widget with a Timer / Stopwatch switch at the top. */
final class TimerCard extends Card {
    private static final int[] PRESETS = {1, 5, 10, 15, 20, 30, 45, 60, 90};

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

    @Override
    public void tick(long now, boolean sec) {
        if ((stopwatchMode() && Timers.swRun) || sec) invalidate();
    }

    @Override
    void draw(Canvas c, int w, int h) {
        final Context ctx = getContext();
        long now = System.currentTimeMillis();
        float pad = Math.min(w, h) * 0.06f;
        boolean sw = stopwatchMode();

        // Timer | Stopwatch switch
        float th = Math.max(h * 0.11f, 34 * d), tw = Math.min(w - 2 * pad, th * 7.2f);
        float tl = (w - tw) / 2f, tt = pad * 0.8f, in = th * 0.08f, half = tw / 2f;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(CHIP);
        rr.set(tl, tt, tl + tw, tt + th);
        c.drawRoundRect(rr, th / 2, th / 2, p);
        float ls = th * 0.42f;
        pill(c, tl + in, tt + in, tl + half - in / 2, tt + th - in, sw ? CHIP : CHIP_ON, "Timer", sw ? DIM : INK, ls, () -> setMode(false));
        pill(c, tl + half + in / 2, tt + in, tl + tw - in, tt + th - in, sw ? CHIP_ON : CHIP, "Stopwatch", sw ? INK : DIM, ls, () -> setMode(true));

        float top = tt + th + pad * 0.6f, bot = h - pad;
        if (sw) drawStopwatch(c, ctx, w, top, bot, now);
        else drawTimer(c, ctx, w, h, pad, top, bot, now);
    }

    private void drawTimer(Canvas c, final Context ctx, int w, int h, float pad, float top, float bot, long now) {
        boolean wide = w > h * 0.95f;
        float rx, ry, r, cx0, cy0, cx1, cy1;
        if (wide) {
            float lw = w * 0.47f;
            r = Math.min((lw - pad) / 2f, (bot - top) / 2f) * 0.9f;
            rx = pad * 0.5f + lw / 2f;
            ry = (top + bot) / 2f;
            cx0 = w * 0.5f;
            cx1 = w - pad;
            cy0 = top;
            cy1 = bot;
        } else {
            float rh = (bot - top) * 0.45f;
            r = Math.min(w * 0.3f, rh / 2f) * 0.92f;
            rx = w / 2f;
            ry = top + rh / 2f;
            cx0 = pad;
            cx1 = w - pad;
            cy0 = top + rh + pad * 0.3f;
            cy1 = bot;
        }
        long left = Timers.timerLeft(now);
        float frac = Timers.dur > 0 ? Math.min(1f, left / (float) Timers.dur) : 0;
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.1f);
        p.setColor(CHIP);
        c.drawCircle(rx, ry, r, p);
        p.setColor(acc());
        rr.set(rx - r, ry - r, rx + r, ry + r);
        if (frac > 0) c.drawArc(rr, -90, 360f * frac, false, p);
        String ts = Fmt.dur(left);
        float fs = fit(ts, r * 0.5f, r * 1.45f, LIGHT);
        text(c, ts, rx, ry + fs * 0.36f, fs, INK, LIGHT, Paint.Align.CENTER);
        String st = Timers.run ? "Running" : (left < Timers.dur && left > 0 ? "Paused" : "Timer");
        text(c, st, rx, ry - fs * 0.7f, fs * 0.3f, DIM, MED, Paint.Align.CENTER);

        // controls: 3x3 presets, -1/+1 row, Reset / Start row
        float rowH = (cy1 - cy0) / 5.6f, gap = rowH * 0.18f, chipH = rowH - gap;
        float colW = (cx1 - cx0) / 3f;
        boolean idle = !Timers.run;
        for (int i = 0; i < PRESETS.length; i++) {
            final int mins = PRESETS[i];
            int col = i % 3, row = i / 3;
            float l = cx0 + colW * col + gap / 2, r2 = cx0 + colW * (col + 1) - gap / 2;
            float t0 = cy0 + rowH * row;
            boolean on = Timers.dur == mins * 60000L;
            int fill = on ? acc() : CHIP, fg = on ? 0xFF000000 : (idle ? INK : DIM);
            String lab = mins < 60 ? mins + "m" : (mins / 60) + "h" + (mins % 60 > 0 ? (mins % 60) + "m" : "");
            pill(c, l, t0, r2, t0 + chipH, fill, lab, fg, chipH * 0.45f,
                    idle ? () -> Timers.setDuration(ctx, mins * 60000L) : null);
        }
        float t3 = cy0 + rowH * 3, mw = (cx1 - cx0) / 2f;
        pill(c, cx0 + gap / 2, t3, cx0 + mw - gap / 2, t3 + chipH, CHIP, "−1 min", idle ? INK : DIM, chipH * 0.42f,
                idle ? () -> Timers.setDuration(ctx, Timers.dur - 60000L) : null);
        pill(c, cx0 + mw + gap / 2, t3, cx1 - gap / 2, t3 + chipH, CHIP, "+1 min", idle ? INK : DIM, chipH * 0.42f,
                idle ? () -> Timers.setDuration(ctx, Timers.dur + 60000L) : null);
        float t4 = cy0 + rowH * 4.15f, bh = Math.min(rowH * 1.4f, cy1 - t4);
        pill(c, cx0 + gap / 2, t4, cx0 + mw - gap / 2, t4 + bh, CHIP, "Reset", INK, bh * 0.36f, () -> Timers.resetTimer(ctx));
        String go = Timers.run ? "Pause" : (left < Timers.dur && left > 0 ? "Resume" : "Start");
        pill(c, cx0 + mw + gap / 2, t4, cx1 - gap / 2, t4 + bh, Timers.run ? 0xFF4A1512 : 0xFF0F3D1E, go,
                Timers.run ? 0xFFFF6961 : GREEN, bh * 0.36f, () -> Timers.toggleTimer(ctx));
    }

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
