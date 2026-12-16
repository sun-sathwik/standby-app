package com.sath.standby;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.FrameLayout;

import java.util.ArrayList;

/**
 * Shows one child at a time. Swipe up/down (or left/right when horizontal) to change.
 * side: -1 dots on the left, 1 dots on the right (both reserve space), 2 dots overlaid at right, 0 none.
 */
final class Stack extends FrameLayout {
    final ArrayList<View> items = new ArrayList<>();
    final boolean horiz;
    final int side;
    final String key;
    int idx;

    private float x0, y0;
    private final int slop;
    private final float dens;
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);

    Stack(Context c, String key, boolean horiz, int side, View... views) {
        super(c);
        this.key = key;
        this.horiz = horiz;
        this.side = side;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        dens = c.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        int pad = (side == -1 || side == 1) ? (int) (14 * dens) : 0;
        setPadding(side == -1 ? pad : 0, 0, side == 1 ? pad : 0, 0);
        for (View v : views) {
            items.add(v);
            addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        idx = Math.max(0, Math.min(views.length - 1, Prefs.sp(c).getInt(key, 0)));
        show(0);
    }

    private void show(int dir) {
        show(dir, -1);
    }

    /** Shows items[idx]. dir: 1 next, -1 previous, 0 no animation. old: the item leaving, or -1. */
    private void show(int dir, int old) {
        for (View v : items) v.animate().cancel();
        for (int i = 0; i < items.size(); i++) {
            if (i != idx && i != old) {
                View o = items.get(i);
                o.setVisibility(INVISIBLE);
                reset(o);
            }
        }
        View v = items.get(idx);
        v.setVisibility(VISIBLE);
        float size = horiz ? getWidth() : getHeight();
        if (dir != 0 && size > 0 && Motion.enabled()) {
            if (old >= 0 && old != idx) {
                // the old widget keeps going the way it was pushed, and leaves quickly
                final View o = items.get(old);
                float out = -dir * size * 0.16f;
                o.animate().setStartDelay(0).alpha(0f).scaleX(0.96f).scaleY(0.96f)
                        .translationX(horiz ? out : 0f).translationY(horiz ? 0f : out)
                        .setDuration(180).setInterpolator(Motion.OUT)
                        .withEndAction(() -> {
                            if (items.indexOf(o) != idx) {
                                o.setVisibility(INVISIBLE);
                                reset(o);
                            }
                        }).start();
            }
            // the new widget comes in from the side the finger is moving away from
            float in = dir * size * 0.12f;
            v.setTranslationX(horiz ? in : 0f);
            v.setTranslationY(horiz ? 0f : in);
            v.setScaleX(0.97f);
            v.setScaleY(0.97f);
            v.setAlpha(0f);
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                    .setStartDelay(40).setDuration(300).setInterpolator(Motion.OUT).start();
        } else {
            reset(v);
            if (old >= 0 && old != idx) {
                items.get(old).setVisibility(INVISIBLE);
                reset(items.get(old));
            }
        }
        Prefs.sp(getContext()).edit().putInt(key, idx).apply();
        invalidate();
    }

    private static void reset(View v) {
        v.setAlpha(1f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
    }

    void step(int dir) {
        int n = items.size();
        if (n < 2) return;
        int old = idx;
        idx = (idx + dir + n) % n;
        show(dir, old);
    }

    void select(int i) {
        if (i < 0 || i >= items.size() || i == idx) return;
        int dir = i > idx ? 1 : -1;
        int old = idx;
        idx = i;
        show(dir, old);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX();
                y0 = e.getY();
                track(e, true);
                return false;
            case MotionEvent.ACTION_MOVE: {
                track(e, false);
                float dx = e.getX() - x0, dy = e.getY() - y0;
                float along = horiz ? Math.abs(dx) : Math.abs(dy);
                float across = horiz ? Math.abs(dy) : Math.abs(dx);
                if (along > slop * 2 && along > across * 1.3f) {
                    beginDrag();
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX();
                y0 = e.getY();
                track(e, true);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                return true; // ignore a second finger
            case MotionEvent.ACTION_MOVE: {
                track(e, false);
                float dx = e.getX() - x0, dy = e.getY() - y0;
                float along = horiz ? dx : dy, across = horiz ? dy : dx;
                if (!dragging && Math.abs(along) > slop * 2 && Math.abs(along) > Math.abs(across)) beginDrag();
                if (dragging) follow(along);
                return true;
            }
            case MotionEvent.ACTION_UP: {
                track(e, false);
                float dx = e.getX() - x0, dy = e.getY() - y0;
                float along = horiz ? dx : dy, across = horiz ? dy : dx;
                float vel = 0;
                if (vt != null) {
                    vt.computeCurrentVelocity(1000);
                    vel = horiz ? vt.getXVelocity() : vt.getYVelocity();
                }
                float size = horiz ? getWidth() : getHeight();
                // a quick flick is enough; a slow drag has to go a fifth of the way
                boolean flick = Math.abs(vel) > 350 * dens && Math.signum(vel) == Math.signum(along);
                boolean far = Math.abs(along) > size * 0.2f;
                boolean moved = Math.abs(along) > slop * 2 && Math.abs(along) > Math.abs(across);
                if (moved && (flick || far) && items.size() > 1) step(along < 0 ? 1 : -1);
                else if (dragging) settle();
                endDrag();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (dragging) settle();
                endDrag();
                return true;
            default:
                return true;
        }
    }

    private boolean dragging;
    private VelocityTracker vt;

    private void track(MotionEvent e, boolean start) {
        if (start) {
            if (vt != null) vt.recycle();
            vt = VelocityTracker.obtain();
        }
        if (vt != null) vt.addMovement(e);
    }

    private void beginDrag() {
        if (dragging) return;
        dragging = true;
        ViewParent vp = getParent();
        if (vp != null) vp.requestDisallowInterceptTouchEvent(true);
        items.get(idx).animate().cancel();
    }

    /** The widget follows the finger, with resistance, and fades a little. */
    private void follow(float along) {
        View v = items.get(idx);
        float size = Math.max(1, horiz ? getWidth() : getHeight());
        float sign = Math.signum(along), a = Math.abs(along) - slop * 2;
        if (a < 0) a = 0;
        float t = sign * size * 0.35f * (1f - 1f / (a / (size * 0.6f) + 1f)); // slows down as it goes
        if (horiz) v.setTranslationX(t);
        else v.setTranslationY(t);
        float f = Math.min(1f, Math.abs(t) / (size * 0.35f));
        v.setAlpha(1f - 0.35f * f);
        v.setScaleX(1f - 0.03f * f);
        v.setScaleY(1f - 0.03f * f);
    }

    /** Not far enough: spring back into place. */
    private void settle() {
        items.get(idx).animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                .setStartDelay(0).setDuration(240).setInterpolator(Motion.OUT).start();
    }

    private void endDrag() {
        dragging = false;
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        int n = items.size();
        if (n < 2 || side == 0 && !horiz) return;
        float r = 2.6f * dens, gap = 10 * dens;
        if (horiz) {
            float cy = getHeight() - 8 * dens, x = getWidth() / 2f - (n - 1) * gap / 2f;
            for (int i = 0; i < n; i++) {
                dot.setColor(i == idx ? 0xFF8E8E93 : 0xFF3A3A3C);
                c.drawCircle(x + i * gap, cy, i == idx ? r * 1.25f : r, dot);
            }
        } else {
            float cx = side == -1 ? getPaddingLeft() / 2f
                    : side == 1 ? getWidth() - getPaddingRight() / 2f
                    : getWidth() - 10 * dens;
            float y = getHeight() / 2f - (n - 1) * gap / 2f;
            for (int i = 0; i < n; i++) {
                dot.setColor(i == idx ? 0xFF8E8E93 : 0xFF3A3A3C);
                c.drawCircle(cx, y + i * gap, i == idx ? r * 1.25f : r, dot);
            }
        }
    }
}
