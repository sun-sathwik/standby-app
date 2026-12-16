package com.sath.standby;

import android.animation.ValueAnimator;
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

    /** Index of the tap area under (x, y), or -1. */
    int hitAt(float x, float y) {
        for (int i = hitR.size() - 1; i >= 0; i--) {
            RectF r = new RectF(hitR.get(i));
            r.inset(-slop / 2f, -slop / 2f);
            if (r.contains(x, y)) return i;
        }
        return -1;
    }

    // press feedback: the touched button shrinks a little and brightens, then eases back
    private int pressed = -1;
    private float pressT;
    private ValueAnimator pressAnim;

    private void press(int i) {
        if (pressAnim != null) pressAnim.cancel();
        pressed = i;
        pressAnim = ValueAnimator.ofFloat(pressT, 1f);
        pressAnim.setDuration(110);
        pressAnim.setInterpolator(Motion.OUT);
        pressAnim.addUpdateListener(an -> {
            pressT = (float) an.getAnimatedValue();
            invalidate();
        });
        pressAnim.start();
    }

    private void release() {
        if (pressed < 0) return;
        if (pressAnim != null) pressAnim.cancel();
        pressAnim = ValueAnimator.ofFloat(pressT, 0f);
        pressAnim.setDuration(200);
        pressAnim.setInterpolator(Motion.OUT);
        pressAnim.addUpdateListener(an -> {
            pressT = (float) an.getAnimatedValue();
            if (pressT <= 0f) pressed = -1;
            invalidate();
        });
        pressAnim.start();
    }

    /** How pressed tap area i is right now, 0..1. */
    float pressOf(int i) {
        return i == pressed ? pressT : 0f;
    }

    /** Index the next registered tap area will get. */
    int nextHit() {
        return hitR.size();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (hitR.isEmpty()) return false;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            int i = hitAt(downX, downY);
            if (i >= 0) press(i);
            return true;
        }
        if (a == MotionEvent.ACTION_MOVE) {
            if (pressed >= 0 && Math.hypot(e.getX() - downX, e.getY() - downY) >= slop * 2) release();
            return true;
        }
        if (a == MotionEvent.ACTION_CANCEL) {
            release();
            return true;
        }
        if (a == MotionEvent.ACTION_UP) {
            float x = e.getX(), y = e.getY();
            if (Math.hypot(x - downX, y - downY) < slop * 2) {
                int i = hitAt(x, y);
                if (i >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    hitA.get(i).run();
                    invalidate();
                }
            }
            release();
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
        float k = a != null ? pressOf(nextHit()) : 0f;
        if (a != null) hit(l, tp, r, b, a);
        float cx = (l + r) / 2f, cy = (tp + b) / 2f, sc = 1f - 0.04f * k;
        float hw = (r - l) / 2f * sc, hh = (b - tp) / 2f * sc;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(k > 0 ? Motion.mix(fill, fill | 0x00FFFFFF, 0.12f * k) : fill);
        rr.set(cx - hw, cy - hh, cx + hw, cy + hh);
        c.drawRoundRect(rr, hh, hh, p);
        if (label == null || label.isEmpty()) return;
        float s = fit(label, size * sc, hw * 2 * 0.86f, MED);
        text(c, label, cx, mid(cy, s, MED), s, fg, MED, Paint.Align.CENTER);
    }

    /** One calendar event row: colour bar, title, time. */
    void eventRow(Canvas c, CalRepo.Ev e, float x, float y, float w, float ih, String prefix) {
        float k = pressOf(nextHit());
        if (k > 0) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(alpha(0xFFFFFFFF, 0.08f * k));
            rr.set(x - ih * 0.08f, y, x + w, y + ih);
            c.drawRoundRect(rr, ih * 0.2f, ih * 0.2f, p);
        }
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
