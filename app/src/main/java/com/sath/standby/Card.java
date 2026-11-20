package com.sath.standby;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;

/** A widget drawn with Canvas. Buttons are registered as tap areas while drawing. */
abstract class Card extends View implements Tick {
    static final int BG = 0xFF141416, INK = 0xFFF5F5F7, DIM = 0xFF8E8E93, LINE = 0xFF2C2C2E,
            CHIP = 0xFF2C2C2E, CHIP_ON = 0xFF48484A, GREEN = 0xFF30D158, RED = 0xFFFF453A;
    static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static final Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface BLACK = Typeface.create("sans-serif-black", Typeface.NORMAL);

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final RectF rr = new RectF();
    final float d;
    final int slop;
    boolean bg = true;
    StandbyView.Host host;

    private final ArrayList<RectF> hitR = new ArrayList<>();
    private final ArrayList<Runnable> hitA = new ArrayList<>();
    private float downX, downY;

    Card(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    int acc() {
        return Prefs.accent(getContext());
    }

    @Override
    protected void onDraw(Canvas c) {
        hitR.clear();
        hitA.clear();
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (bg) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(BG);
            rr.set(0, 0, w, h);
            float rad = Math.min(w, h) * 0.1f;
            c.drawRoundRect(rr, rad, rad, p);
        }
        draw(c, w, h);
    }

    abstract void draw(Canvas c, int w, int h);

    void hit(float l, float tp, float r, float b, Runnable a) {
        hitR.add(new RectF(l, tp, r, b));
        hitA.add(a);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (hitR.isEmpty()) return false;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            return true;
        }
        if (a == MotionEvent.ACTION_UP) {
            float x = e.getX(), y = e.getY();
            if (Math.hypot(x - downX, y - downY) < slop * 2) {
                for (int i = hitR.size() - 1; i >= 0; i--) {
                    RectF r = new RectF(hitR.get(i));
                    r.inset(-slop / 2f, -slop / 2f);
                    if (r.contains(x, y)) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        hitA.get(i).run();
                        invalidate();
                        return true;
                    }
                }
            }
        }
        return true;
    }

    @Override
    public void tick(long now, boolean secondChanged) {
        if (secondChanged) invalidate();
    }

    float text(Canvas c, String s, float x, float y, float size, int color, Typeface tf, Paint.Align al) {
        t.setShader(null);
        t.setTypeface(tf);
        t.setTextSize(size);
        t.setColor(color);
        t.setTextAlign(al);
        c.drawText(s, x, y, t);
        return t.measureText(s);
    }

    float measure(String s, float size, Typeface tf) {
        t.setTypeface(tf);
        t.setTextSize(size);
        return t.measureText(s);
    }

    /** Shrinks size so the text fits in maxW. */
    float fit(String s, float size, float maxW, Typeface tf) {
        float m = measure(s, size, tf);
        return m > maxW ? size * maxW / m : size;
    }

    String ell(String s, float size, Typeface tf, float maxW) {
        t.setTypeface(tf);
        t.setTextSize(size);
        return TextUtils.ellipsize(s, t, Math.max(0, maxW), TextUtils.TruncateAt.END).toString();
    }

    /** Baseline that vertically centres text of this size on cy. */
    float mid(float cy, float size, Typeface tf) {
        t.setTypeface(tf);
        t.setTextSize(size);
        return cy - (t.descent() + t.ascent()) / 2f;
    }

    void pill(Canvas c, float l, float tp, float r, float b, int fill, String label, int fg, float size, Runnable a) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        rr.set(l, tp, r, b);
        float rad = (b - tp) / 2f;
        c.drawRoundRect(rr, rad, rad, p);
        float s = fit(label, size, (r - l) * 0.86f, MED);
        text(c, label, (l + r) / 2f, mid((tp + b) / 2f, s, MED), s, fg, MED, Paint.Align.CENTER);
        if (a != null) hit(l, tp, r, b, a);
    }

    /** One calendar event row: colour bar, title, time. */
    void eventRow(Canvas c, CalRepo.Ev e, float x, float y, float w, float ih, String prefix) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(e.color);
        rr.set(x, y + ih * 0.14f, x + Math.max(3 * d, ih * 0.06f), y + ih * 0.86f);
        c.drawRoundRect(rr, 2 * d, 2 * d, p);
        float tx = x + ih * 0.2f, tw = w - ih * 0.2f;
        float s1 = ih * 0.33f, s2 = ih * 0.26f;
        text(c, ell(e.title, s1, MED, tw), tx, y + ih * 0.46f, s1, INK, MED, Paint.Align.LEFT);
        String when = e.allDay ? "All day"
                : Fmt.hmS(getContext(), e.begin) + " – " + Fmt.hmS(getContext(), e.end);
        if (prefix != null) when = prefix + " · " + when;
        text(c, ell(when, s2, REG, tw), tx, y + ih * 0.82f, s2, DIM, REG, Paint.Align.LEFT);
        final CalRepo.Ev ev = e;
        hit(x, y, x + w, y + ih, () -> {
            if (host != null) host.launch(CalRepo.viewIntent(ev));
        });
    }

    static int alpha(int col, float a) {
        return (col & 0x00FFFFFF) | (Math.round(Math.max(0f, Math.min(1f, a)) * 255) << 24);
    }
}
