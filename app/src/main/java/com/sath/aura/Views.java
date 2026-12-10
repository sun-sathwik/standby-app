package com.sath.aura;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Custom views: the living background, the seek bar, the thin progress line; plus the lyrics parser. */
final class Views {

    /** Deep background with three slow-drifting glows tinted by the album art. */
    static final class Bg extends View {
        final Paint base = new Paint(), blob = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int[] cols = {0xFF6B4BD8, 0xFF2E7BD6, 0xFFC0469A};
        final int[] target = cols.clone();
        final RadialGradient[] g = new RadialGradient[3];
        final Matrix m = new Matrix();
        boolean running = true;
        final long t0 = System.currentTimeMillis();

        Bg(Context c) { super(c); base.setColor(U.BG); }

        static final class TopWash {
            final int h; final Paint p = new Paint();
            TopWash(int h, int col) {
                this.h = h;
                p.setShader(new android.graphics.LinearGradient(0, 0, 0, h * 0.45f, U.alpha(U.mix(col, 0xFF000000, 0.35f), 0x99), 0x00121212, Shader.TileMode.CLAMP));
            }
        }
        TopWash top;

        void tint(int c) {
            float[] hsv = new float[3];
            android.graphics.Color.colorToHSV(c, hsv);
            for (int i = 0; i < 3; i++) {
                float[] h = hsv.clone();
                h[0] = (h[0] + i * 38 + 360) % 360;
                h[1] = Math.min(0.9f, h[1] + 0.05f * i);
                h[2] = 0.78f - i * 0.1f;
                target[i] = android.graphics.Color.HSVToColor(h);
            }
            invalidate();
        }

        void setRunning(boolean r) { running = r && U.GLASS; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (!U.GLASS) { // classic: near-black with a soft wash of the album colour at the top
                base.setColor(U.CLASSIC_BG);
                c.drawRect(0, 0, w, h, base);
                if (cols[0] != target[0]) { cols[0] = U.mix(cols[0], target[0], 0.08f); top = null; postInvalidateOnAnimation(); }
                if (top == null || top.h != h) top = new TopWash(h, cols[0]);
                c.drawRect(0, 0, w, h * 0.45f, top.p);
                return;
            }
            c.drawRect(0, 0, w, h, base);
            float t = (System.currentTimeMillis() - t0) / 1000f;
            boolean moving = false;
            for (int i = 0; i < 3; i++) {
                if (cols[i] != target[i]) {
                    cols[i] = U.mix(cols[i], target[i], 0.06f);
                    if (Math.abs(android.graphics.Color.red(cols[i]) - android.graphics.Color.red(target[i])) < 3
                            && Math.abs(android.graphics.Color.blue(cols[i]) - android.graphics.Color.blue(target[i])) < 3) cols[i] = target[i];
                    g[i] = null;
                    moving = true;
                }
                float r = w * (0.95f - i * 0.12f);
                if (g[i] == null) g[i] = new RadialGradient(0, 0, r, new int[]{U.alpha(cols[i], 0x70), U.alpha(cols[i], 0x22), 0},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                double a = t * (0.07 + i * 0.025) + i * 2.1;
                float cx = w * (0.5f + 0.42f * (float) Math.cos(a) * (i == 1 ? -1 : 1));
                float cy = h * (0.18f + i * 0.28f + 0.12f * (float) Math.sin(a * 1.3));
                m.setTranslate(cx, cy);
                g[i].setLocalMatrix(m);
                blob.setShader(g[i]);
                c.drawRect(0, 0, w, h, blob);
            }
            if (running || moving) {
                postInvalidateOnAnimation();
                Glass.invalidateAll();
            }
        }
    }

    /** Seek bar: a glass track that thickens while you drag. */
    static final class Scrub extends View {
        interface L { void seek(long ms); void dragging(long ms); }

        final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
                knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        long pos, dur;
        boolean drag;
        L l;

        Scrub(Context c) {
            super(c);
            track.setColor(0x33FFFFFF);
            fill.setColor(0xFFFFFFFF);
            knob.setColor(0xFFFFFFFF);
            knob.setShadowLayer(U.dp(4), 0, U.dp(1), 0x66000000);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void set(long p, long d) { if (!drag) { pos = p; dur = d; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float pad = U.dp(8), h = drag ? U.dp(7) : U.dp(4);
            float w = getWidth() - pad * 2, cy = getHeight() / 2f;
            float f = dur <= 0 ? 0 : Math.max(0, Math.min(1, pos / (float) dur));
            c.drawRoundRect(new RectF(pad, cy - h / 2, pad + w, cy + h / 2), h, h, track);
            c.drawRoundRect(new RectF(pad, cy - h / 2, pad + w * f, cy + h / 2), h, h, fill);
            c.drawCircle(pad + w * f, cy, drag ? U.dp(9) : U.dp(6), knob);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (dur <= 0) return false;
            float pad = U.dp(8);
            float f = Math.max(0, Math.min(1, (e.getX() - pad) / (getWidth() - pad * 2)));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    drag = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                case MotionEvent.ACTION_MOVE:
                    pos = (long) (f * dur);
                    if (l != null) l.dragging(pos);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    drag = false;
                    pos = (long) (f * dur);
                    if (l != null) l.seek(pos);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    drag = false;
                    invalidate();
                    return true;
            }
            return true;
        }
    }

    /** Thin line for the mini player and download progress. */
    static final class Line extends View {
        final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        float f = -1;

        Line(Context c, int color) { super(c); bg.setColor(0x26FFFFFF); fg.setColor(color); }

        void set(float v) { if (v != f) { f = v; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight();
            c.drawRoundRect(new RectF(0, 0, getWidth(), h), h, h, bg);
            if (f < 0) {
                // unknown size: a moving shimmer
                float t = (System.currentTimeMillis() % 1400) / 1400f;
                float x = t * getWidth() * 1.3f - getWidth() * 0.3f;
                c.drawRoundRect(new RectF(Math.max(0, x), 0, Math.min(getWidth(), x + getWidth() * 0.3f), h), h, h, fg);
                postInvalidateOnAnimation();
            } else c.drawRoundRect(new RectF(0, 0, getWidth() * Math.min(1, f), h), h, h, fg);
        }
    }

    /** Parsed lyrics. Synced (.lrc) when every line has a time; plain otherwise. */
    static final class Lyrics {
        final ArrayList<Long> times = new ArrayList<>();
        final ArrayList<String> lines = new ArrayList<>();
        boolean synced;

        static Lyrics parse(String txt) {
            Lyrics l = new Lyrics();
            if (txt == null) return l;
            Pattern tag = Pattern.compile("\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
            ArrayList<long[]> idx = new ArrayList<>();
            ArrayList<String> plain = new ArrayList<>();
            for (String raw : txt.split("\n")) {
                String line = raw.trim();
                if (line.matches("^\\[[a-zA-Z]+:.*]$")) continue; // [ar:..] [ti:..] headers
                Matcher m = tag.matcher(line);
                ArrayList<Long> ts = new ArrayList<>();
                int end = 0;
                while (m.find() && m.start() == end) {
                    long ms = Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000;
                    if (m.group(3) != null) {
                        String frac = m.group(3);
                        ms += Long.parseLong(frac) * (frac.length() == 1 ? 100 : frac.length() == 2 ? 10 : 1);
                    }
                    ts.add(ms);
                    end = m.end();
                }
                String text = line.substring(end).trim();
                if (ts.isEmpty()) { if (!line.isEmpty()) plain.add(line); continue; }
                for (long t : ts) { idx.add(new long[]{t, plain.size() + idx.size()}); l.pending.add(text); }
            }
            if (!idx.isEmpty()) {
                l.synced = true;
                ArrayList<Integer> order = new ArrayList<>();
                for (int i = 0; i < idx.size(); i++) order.add(i);
                order.sort((a, b) -> Long.compare(idx.get(a)[0], idx.get(b)[0]));
                for (int i : order) { l.times.add(idx.get(i)[0]); l.lines.add(l.pending.get(i)); }
            } else l.lines.addAll(plain);
            return l;
        }

        final ArrayList<String> pending = new ArrayList<>();

        int at(long ms) {
            if (!synced) return -1;
            int i = -1;
            for (int k = 0; k < times.size(); k++) { if (times.get(k) <= ms + 150) i = k; else break; }
            return i;
        }

        boolean empty() { return lines.isEmpty(); }
    }

    private Views() { }
}
