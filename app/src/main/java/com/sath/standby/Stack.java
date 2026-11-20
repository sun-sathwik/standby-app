package com.sath.standby;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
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
        for (int i = 0; i < items.size(); i++) items.get(i).setVisibility(i == idx ? VISIBLE : INVISIBLE);
        View v = items.get(idx);
        if (dir != 0) {
            float off = (horiz ? getWidth() : getHeight()) * 0.08f * dir;
            if (horiz) v.setTranslationX(off);
            else v.setTranslationY(off);
            v.setAlpha(0f);
            v.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(260).start();
        }
        Prefs.sp(getContext()).edit().putInt(key, idx).apply();
        invalidate();
    }

    void step(int dir) {
        int n = items.size();
        if (n < 2) return;
        idx = (idx + dir + n) % n;
        show(dir);
    }

    void select(int i) {
        if (i < 0 || i >= items.size() || i == idx) return;
        int dir = i > idx ? 1 : -1;
        idx = i;
        show(dir);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX();
                y0 = e.getY();
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - x0, dy = e.getY() - y0;
                float along = horiz ? Math.abs(dx) : Math.abs(dy);
                float across = horiz ? Math.abs(dy) : Math.abs(dx);
                if (along > slop * 2 && along > across * 1.3f) {
                    ViewParent vp = getParent();
                    if (vp != null) vp.requestDisallowInterceptTouchEvent(true);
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
                return true;
            case MotionEvent.ACTION_UP: {
                float dx = e.getX() - x0, dy = e.getY() - y0;
                float along = horiz ? dx : dy;
                float across = horiz ? dy : dx;
                if (Math.abs(along) > slop * 2 && Math.abs(along) > Math.abs(across)) step(along < 0 ? 1 : -1);
                return true;
            }
            default:
                return true;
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
