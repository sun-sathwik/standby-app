package com.sath.standby;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Calendar;
import java.util.TimeZone;

/** Clock widgets and full-screen clock faces. */
final class ClockCards {
    private ClockCards() {}

    /** Analog clock — used as a widget and as a full-screen face. */
    static final class Analog extends Card {
        Analog(Context c) {
            super(c);
            bg = false;
        }

        @Override
        public void tick(long now, boolean sec) {
            if (sec || Prefs.secs(getContext())) invalidate();
        }

        @Override
        void draw(Canvas c, int w, int h) {
            float s = Math.min(w, h) / 2f * 0.95f, cx = w / 2f, cy = h / 2f;
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            c.drawCircle(cx, cy, s, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 60; i++) {
                double a = i * Math.PI / 30;
                boolean big = i % 5 == 0;
                float r1 = s * (big ? 0.86f : 0.91f), r2 = s * 0.96f;
                float sn = (float) Math.sin(a), cs = (float) Math.cos(a);
                p.setColor(big ? 0xFFD1D1D6 : 0xFF48484A);
                p.setStrokeWidth(s * (big ? 0.022f : 0.011f));
                c.drawLine(cx + r1 * sn, cy - r1 * cs, cx + r2 * sn, cy - r2 * cs, p);
            }
            float ns = s * 0.17f;
            for (int n = 1; n <= 12; n++) {
                double a = n * Math.PI / 6;
                float x = cx + s * 0.71f * (float) Math.sin(a), y = cy - s * 0.71f * (float) Math.cos(a);
                text(c, String.valueOf(n), x, mid(y, ns, MED), ns, INK, MED, Paint.Align.CENTER);
            }
            Calendar k = Fmt.at(System.currentTimeMillis());
            float sec = k.get(Calendar.SECOND) + k.get(Calendar.MILLISECOND) / 1000f;
            float min = k.get(Calendar.MINUTE) + sec / 60f;
            float hr = k.get(Calendar.HOUR) + min / 60f;
            hand(c, cx, cy, hr * 30, 0, s * 0.5f, s * 0.075f, INK);
            hand(c, cx, cy, min * 6, 0, s * 0.78f, s * 0.055f, INK);
            int a = acc();
            if (Prefs.secs(getContext())) hand(c, cx, cy, sec * 6, s * 0.2f, s * 0.87f, s * 0.018f, a);
            p.setStyle(Paint.Style.FILL);
            p.setColor(a);
            c.drawCircle(cx, cy, s * 0.045f, p);
            p.setColor(0xFF000000);
            c.drawCircle(cx, cy, s * 0.018f, p);
        }

        private void hand(Canvas c, float cx, float cy, float deg, float back, float len, float wd, int col) {
            double a = Math.toRadians(deg);
            float sn = (float) Math.sin(a), cs = (float) Math.cos(a);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(wd);
            p.setColor(col);
            c.drawLine(cx - back * sn, cy + back * cs, cx + len * sn, cy - len * cs, p);
        }
    }

    /** Digital clock widget: weekday, time, date. */
    static final class Digital extends Card {
        Digital(Context c) {
            super(c);
        }

        @Override
        void draw(Canvas c, int w, int h) {
            Calendar k = Fmt.at(System.currentTimeMillis());
            String[] s = Fmt.hm(getContext(), k);
            float big = fit(s[0], h * 0.36f, w * 0.7f, LIGHT);
            float tw = measure(s[0], big, LIGHT);
            float as = big * 0.28f;
            float aw = s[1].isEmpty() ? 0 : measure(s[1], as, MED) + big * 0.06f;
            float x = (w - tw - aw) / 2f, y = h * 0.6f;
            text(c, s[0], x, y, big, INK, LIGHT, Paint.Align.LEFT);
            if (aw > 0) text(c, s[1], x + tw + big * 0.06f, y, as, DIM, MED, Paint.Align.LEFT);
            text(c, Fmt.weekday(k), w / 2f, y - big * 0.95f, h * 0.075f, acc(), MED, Paint.Align.CENTER);
            text(c, Fmt.dayMonth(k), w / 2f, y + h * 0.14f, h * 0.07f, DIM, MED, Paint.Align.CENTER);
        }
    }

    /** World clock widget: three cities. */
    static final class World extends Card {
        World(Context c) {
            super(c);
        }

        @Override
        void draw(Canvas c, int w, int h) {
            String[] z = Prefs.zones(getContext());
            int n = Math.max(1, z.length);
            float pad = Math.min(w, h) * 0.08f, rowH = (h - 2 * pad) / n;
            long now = System.currentTimeMillis();
            TimeZone local = TimeZone.getDefault();
            int localKey = Fmt.key(Fmt.at(now));
            for (int i = 0; i < z.length; i++) {
                TimeZone tz = TimeZone.getTimeZone(z[i]);
                Calendar k = Calendar.getInstance(tz);
                k.setTimeInMillis(now);
                String[] s = Fmt.hm(getContext(), k);
                int diff = (tz.getOffset(now) - local.getOffset(now)) / 60000;
                int kk = Fmt.key(k);
                String day = kk == localKey ? "Today" : kk > localKey ? "Tomorrow" : "Yesterday";
                String off = "";
                if (diff != 0) {
                    int ad = Math.abs(diff);
                    off = ", " + (diff > 0 ? "+" : "−") + ad / 60 + (ad % 60 != 0 ? ":" + Fmt.two(ad % 60) : "") + "h";
                }
                float y0 = pad + rowH * i;
                float ts = Math.min(rowH * 0.5f, w * 0.13f), as = ts * 0.4f;
                float aw = s[1].isEmpty() ? 0 : measure(s[1], as, MED) + ts * 0.1f;
                float tx = w - pad - aw;
                float tw = measure(s[0], ts, LIGHT);
                text(c, s[0], tx, y0 + rowH * 0.5f + ts * 0.36f, ts, INK, LIGHT, Paint.Align.RIGHT);
                if (aw > 0) text(c, s[1], tx + ts * 0.1f, y0 + rowH * 0.5f + ts * 0.36f, as, DIM, MED, Paint.Align.LEFT);
                float nameW = w - 2 * pad - tw - aw - pad * 0.5f;
                float ns = Math.min(rowH * 0.27f, h * 0.08f);
                text(c, ell(Prefs.zoneName(z[i]), ns, MED, nameW), pad, y0 + rowH * 0.47f, ns, INK, MED, Paint.Align.LEFT);
                text(c, ell(day + off, ns * 0.72f, REG, nameW), pad, y0 + rowH * 0.47f + ns * 1.05f, ns * 0.72f, DIM, REG, Paint.Align.LEFT);
                if (i < z.length - 1) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(LINE);
                    c.drawRect(pad, y0 + rowH - d * 0.5f, w - pad, y0 + rowH + d * 0.5f, p);
                }
            }
        }
    }

    /** Battery widget with a charging ring, like the iPhone screenshot. */
    static final class BatteryCard extends Card {
        BatteryCard(Context c) {
            super(c);
        }

        @Override
        void draw(Canvas c, int w, int h) {
            float r = Math.min(w * 0.2f, h * 0.3f), cx = w * 0.08f + r * 1.1f, cy = h / 2f;
            int lvl = Battery.known ? Math.max(0, Battery.level) : 0;
            boolean low = lvl <= 20 && !Battery.charging;
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(r * 0.17f);
            p.setColor(CHIP);
            c.drawCircle(cx, cy, r, p);
            p.setColor(low ? RED : GREEN);
            rr.set(cx - r, cy - r, cx + r, cy + r);
            if (lvl > 0) c.drawArc(rr, -90, 360f * lvl / 100f, false, p);
            // phone outline
            float pw = r * 0.42f, ph = r * 0.76f;
            p.setStrokeWidth(r * 0.07f);
            p.setColor(INK);
            rr.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rr, r * 0.1f, r * 0.1f, p);
            if (Battery.charging) {
                Path b = new Path();
                b.moveTo(cx + pw * 0.12f, cy - ph * 0.28f);
                b.lineTo(cx - pw * 0.18f, cy + ph * 0.04f);
                b.lineTo(cx + pw * 0.12f, cy + ph * 0.04f);
                b.lineTo(cx - pw * 0.12f, cy + ph * 0.3f);
                p.setColor(GREEN);
                p.setStrokeWidth(r * 0.06f);
                c.drawPath(b, p);
            }
            float tx = cx + r * 1.45f, avail = w - tx - w * 0.06f;
            String pct = Battery.known ? lvl + "%" : "--";
            float ps = fit(pct, h * 0.2f, avail, LIGHT);
            text(c, pct, tx, cy + ps * 0.15f, ps, INK, LIGHT, Paint.Align.LEFT);
            String st = !Battery.known ? "Battery" : Battery.full ? "Fully charged"
                    : Battery.charging ? "Charging" : "On battery";
            float ss = fit(st, h * 0.065f, avail, MED);
            text(c, st, tx, cy + ps * 0.15f + ss * 1.6f, ss, DIM, MED, Paint.Align.LEFT);
            if (Battery.charging && !Battery.full && Battery.chargeMs > 0) {
                long m = Battery.chargeMs / 60000;
                String full = "Full in " + (m >= 60 ? m / 60 + " h " + m % 60 + " min" : m + " min");
                float fs2 = fit(full, h * 0.058f, avail, REG);
                text(c, full, tx, cy + ps * 0.15f + ss * 1.6f + fs2 * 1.5f, fs2, DIM, REG, Paint.Align.LEFT);
            }
        }
    }

    /** Full-screen: big thin digital time. */
    static final class BigDigital extends Card {
        BigDigital(Context c) {
            super(c);
            bg = false;
        }

        @Override
        void draw(Canvas c, int w, int h) {
            Calendar k = Fmt.at(System.currentTimeMillis());
            String[] s = Fmt.hm(getContext(), k);
            float fs = fit(s[0], h * 0.62f, w * (s[1].isEmpty() ? 0.88f : 0.76f), THIN);
            float tw = measure(s[0], fs, THIN), as = fs * 0.2f;
            float aw = s[1].isEmpty() ? 0 : measure(s[1], as, MED) + fs * 0.05f;
            float x = (w - tw - aw) / 2f, y = h * 0.52f + fs * 0.36f;
            text(c, s[0], x, y, fs, acc(), THIN, Paint.Align.LEFT);
            if (aw > 0) text(c, s[1], x + tw + fs * 0.05f, y, as, DIM, MED, Paint.Align.LEFT);
            text(c, Fmt.weekday(k) + ", " + Fmt.dayMonth(k), w / 2f, h * 0.14f, h * 0.06f, DIM, MED, Paint.Align.CENTER);
        }
    }

    /** Full-screen: big bold numbers with a gradient. */
    static final class FloatFace extends Card {
        FloatFace(Context c) {
            super(c);
            bg = false;
        }

        @Override
        void draw(Canvas c, int w, int h) {
            String s = Fmt.hm(getContext(), Fmt.at(System.currentTimeMillis()))[0];
            float fs = fit(s, h * 0.8f, w * 0.9f, BLACK);
            float y = h * 0.5f + fs * 0.36f;
            t.setTypeface(BLACK);
            t.setTextSize(fs);
            t.setTextAlign(Paint.Align.CENTER);
            t.setColor(0xFFFFFFFF);
            t.setShader(new LinearGradient(0, y - fs * 0.72f, 0, y, 0xFFFFFFFF, acc(), Shader.TileMode.CLAMP));
            c.drawText(s, w / 2f, y, t);
            t.setShader(null);
        }
    }

    /** Full-screen: the sun's path across the sky. */
    static final class Solar extends Card {
        private final Path path = new Path();

        Solar(Context c) {
            super(c);
            bg = false;
        }

        @Override
        void draw(Canvas c, int w, int h) {
            long now = System.currentTimeMillis();
            Calendar k = Fmt.at(now);
            float hour = k.get(Calendar.HOUR_OF_DAY) + k.get(Calendar.MINUTE) / 60f;
            int top, bot;
            if (hour < 5 || hour >= 20) { top = 0xFF02030A; bot = 0xFF0B1233; }
            else if (hour < 7) { top = 0xFF1A2552; bot = 0xFFE0784A; }
            else if (hour < 17) { top = 0xFF1565C0; bot = 0xFF7CC4F5; }
            else { top = 0xFF2A1B4F; bot = 0xFFF06A4A; }
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h, top, bot, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            float h0 = h * 0.64f, amp = h * 0.5f;
            path.reset();
            for (int i = 0; i <= 100; i++) {
                float f = i / 50f, x = w * i / 100f, y = h0 - amp * (float) Math.sin(Math.PI * f);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * d);
            p.setColor(0x59FFFFFF);
            p.setPathEffect(new DashPathEffect(new float[]{6 * d, 8 * d}, 0));
            c.drawPath(path, p);
            p.setPathEffect(null);
            p.setColor(0x40FFFFFF);
            c.drawLine(0, h0, w, h0, p);

            float mins = hour * 60f, f = ((mins - 360 + 1440) % 1440) / 720f;
            float sx = w * f / 2f, sy = h0 - amp * (float) Math.sin(Math.PI * f);
            float sr = Math.min(w, h) * 0.06f;
            p.setStyle(Paint.Style.FILL);
            if (f < 1) {
                p.setShader(new RadialGradient(sx, sy, sr * 1.6f, new int[]{0xFFFFFFFF, 0xFFFFD36B, 0x00FFB43C},
                        new float[]{0.3f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(sx, sy, sr * 1.6f, p);
                p.setShader(null);
            } else {
                p.setColor(0x66DDE3F0);
                c.drawCircle(sx, sy, sr * 0.7f, p);
            }

            String[] s = Fmt.hm(getContext(), k);
            float ts = Math.min(h * 0.3f, w * 0.16f);
            float x = w * 0.05f, y = h * 0.92f;
            float tw = text(c, s[0], x, y, ts, 0xFFFFFFFF, LIGHT, Paint.Align.LEFT);
            if (!s[1].isEmpty()) text(c, s[1], x + tw + ts * 0.06f, y, ts * 0.25f, 0xB3FFFFFF, MED, Paint.Align.LEFT);
            text(c, Fmt.weekday(k) + ", " + Fmt.dayMonth(k), x + ts * 0.03f, y - ts * 0.95f, h * 0.055f, 0xBFFFFFFF, MED, Paint.Align.LEFT);
        }
    }
}
