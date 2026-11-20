package com.sath.standby;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.Calendar;

/** Google Calendar widgets: month + day agenda, and Up next. */
final class CalCards {
    private CalCards() {}

    static final class Month extends Card {
        private int off = 0;   // months away from the current one
        private int sel = 0;   // selected day yyyymmdd

        Month(Context c) {
            super(c);
        }

        @Override
        void draw(Canvas c, int w, int h) {
            long now = System.currentTimeMillis();
            Calendar today = Fmt.at(now);
            final int tk = Fmt.key(today);
            if (sel == 0) sel = tk;
            boolean wide = w > h * 1.05f;
            float pad = Math.min(w, h) * 0.07f;
            float leftW = wide ? (w - 2 * pad) * 0.56f : w - 2 * pad;
            float L = pad, R = pad + leftW;
            float gridBottom = wide ? h - pad : h * 0.66f;

            Calendar m = Calendar.getInstance();
            m.clear();
            m.set(today.get(Calendar.YEAR), today.get(Calendar.MONTH), 1);
            m.add(Calendar.MONTH, off);
            String title = Fmt.month(m) + (m.get(Calendar.YEAR) != today.get(Calendar.YEAR) ? " " + m.get(Calendar.YEAR) : "");

            float hs = Math.min(h * 0.075f, leftW * 0.09f);
            float hy = pad + hs * 0.9f;
            float tw = text(c, ell(title, hs, BOLD, leftW * 0.62f), L, hy, hs, acc(), BOLD, Paint.Align.LEFT);
            hit(L, pad - hs * 0.3f, L + tw, hy + hs * 0.4f, () -> {
                off = 0;
                sel = tk;
            });
            float aw = Math.max(hs * 1.5f, 36 * d);
            text(c, "‹", R - aw * 1.5f, mid(hy - hs * 0.35f, hs * 1.3f, REG), hs * 1.3f, DIM, REG, Paint.Align.CENTER);
            hit(R - aw * 2f, pad - hs * 0.5f, R - aw, hy + hs * 0.5f, () -> off--);
            text(c, "›", R - aw * 0.5f, mid(hy - hs * 0.35f, hs * 1.3f, REG), hs * 1.3f, DIM, REG, Paint.Align.CENTER);
            hit(R - aw, pad - hs * 0.5f, R, hy + hs * 0.5f, () -> off++);

            int first = (m.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Monday first
            int days = m.getActualMaximum(Calendar.DAY_OF_MONTH);
            int rows = (first + days + 6) / 7;
            float cw = leftW / 7f;
            float ws = hs * 0.62f, wy = hy + hs * 0.6f + ws;
            String[] wd = {"M", "T", "W", "T", "F", "S", "S"};
            for (int i = 0; i < 7; i++) text(c, wd[i], L + cw * (i + .5f), wy, ws, DIM, MED, Paint.Align.CENTER);
            float rTop = wy + ws * 0.5f, rh = (gridBottom - rTop) / rows;
            float rad = Math.min(cw, rh) * 0.46f, ds = Math.min(cw, rh) * 0.5f;
            int a = acc();
            for (int day = 1; day <= days; day++) {
                int cell = first + day - 1, col = cell % 7, row = cell / 7;
                float cx = L + cw * (col + .5f), cy = rTop + rh * (row + .5f);
                int key = m.get(Calendar.YEAR) * 10000 + (m.get(Calendar.MONTH) + 1) * 100 + day;
                int fg = col > 4 ? DIM : INK;
                if (key == tk) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(a);
                    c.drawCircle(cx, cy, rad, p);
                    fg = 0xFF000000;
                } else if (key == sel) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1.5f * d, rad * 0.1f));
                    p.setColor(DIM);
                    c.drawCircle(cx, cy, rad, p);
                }
                text(c, String.valueOf(day), cx, mid(cy, ds, key == tk ? BOLD : MED), ds, fg, key == tk ? BOLD : MED, Paint.Align.CENTER);
                if (key != tk && CalRepo.has(key)) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(a);
                    c.drawCircle(cx, cy + rad * 0.82f, Math.max(1.6f * d, rad * 0.09f), p);
                }
                final int fk = key;
                hit(cx - cw / 2, cy - rh / 2, cx + cw / 2, cy + rh / 2, () -> sel = fk);
            }

            // agenda for the selected day
            float X, Y, RW, bottom;
            if (wide) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(LINE);
                float lx = R + pad * 0.5f;
                c.drawRect(lx - d * 0.5f, pad, lx + d * 0.5f, h - pad, p);
                X = R + pad;
                RW = w - pad - X;
                Y = hy;
                bottom = h - pad;
            } else {
                X = pad;
                RW = w - 2 * pad;
                Y = gridBottom + hs * 1.4f;
                bottom = h - pad;
            }
            String lab = Fmt.dayLabel(dayStart(sel), now);
            text(c, lab, X, Y, hs * 0.85f, INK, MED, Paint.Align.LEFT);
            float y = Y + hs * 0.6f;
            if (!CalRepo.permitted) {
                float s = hs * 0.62f;
                text(c, ell("Allow calendar access", s, MED, RW), X, y + s * 1.6f, s, acc(), MED, Paint.Align.LEFT);
                text(c, ell("to show Google Calendar", s, REG, RW), X, y + s * 3f, s, DIM, REG, Paint.Align.LEFT);
                hit(X, y, X + RW, y + s * 3.5f, () -> {
                    if (host != null) host.requestCalendar();
                });
                return;
            }
            ArrayList<CalRepo.Ev> list = CalRepo.on(sel);
            float ih = Math.max(hs * 1.9f, 40 * d);
            int max = Math.max(1, (int) ((bottom - y) / ih));
            if (list.isEmpty()) {
                text(c, "No events", X, y + hs * 1.2f, hs * 0.65f, DIM, REG, Paint.Align.LEFT);
                return;
            }
            int show = list.size() > max ? max - 1 : list.size();
            for (int i = 0; i < show; i++) {
                eventRow(c, list.get(i), X, y, RW, ih, null);
                y += ih;
            }
            if (list.size() > show) {
                text(c, "+" + (list.size() - show) + " more", X, y + ih * 0.5f, ih * 0.28f, DIM, MED, Paint.Align.LEFT);
            }
        }

        private static long dayStart(int key) {
            Calendar k = Calendar.getInstance();
            k.clear();
            k.set(key / 10000, key / 100 % 100 - 1, key % 100);
            return k.getTimeInMillis();
        }
    }

    static final class UpNext extends Card {
        UpNext(Context c) {
            super(c);
        }

        @Override
        void draw(Canvas c, int w, int h) {
            long now = System.currentTimeMillis();
            float pad = Math.min(w, h) * 0.07f;
            float hs = Math.min(h * 0.075f, w * 0.06f);
            float hy = pad + hs * 0.9f;
            text(c, "Up next", pad, hy, hs, acc(), BOLD, Paint.Align.LEFT);
            float y = hy + hs * 0.7f, W = w - 2 * pad;
            if (!CalRepo.permitted) {
                float s = hs * 0.7f;
                text(c, "Allow calendar access to show", pad, y + s * 1.6f, s, INK, MED, Paint.Align.LEFT);
                text(c, "your Google Calendar events", pad, y + s * 3f, s, DIM, REG, Paint.Align.LEFT);
                hit(pad, y, w - pad, y + s * 3.5f, () -> {
                    if (host != null) host.requestCalendar();
                });
                return;
            }
            float ih = Math.max(h * 0.17f, 44 * d);
            int max = Math.max(1, (int) ((h - pad - y) / ih));
            ArrayList<CalRepo.Ev> list = CalRepo.upcoming(now, max);
            if (list.isEmpty()) {
                text(c, "Nothing coming up", pad, y + hs * 1.3f, hs * 0.7f, DIM, REG, Paint.Align.LEFT);
                return;
            }
            for (CalRepo.Ev e : list) {
                String pre = e.begin <= now ? "Now" : Fmt.dayLabel(e.begin, now);
                eventRow(c, e, pad, y, W, ih, pre);
                y += ih;
            }
        }

        @Override
        public void tick(long now, boolean sec) {
            if (sec && now / 1000 % 30 == 0) invalidate();
        }
    }
}
