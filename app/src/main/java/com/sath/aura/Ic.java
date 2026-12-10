package com.sath.aura;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Line icons drawn on a 24-unit grid, so they stay crisp at any size. */
final class Ic extends Drawable {
    static final int HOME = 1, SEARCH = 2, LIB = 3, DL = 4, PLAY = 5, PAUSE = 6, NEXT = 7, PREV = 8,
            SHUF = 9, REP = 10, REP1 = 11, HEART = 12, HEART_F = 13, MORE = 14, PLUS = 15, BACK = 16,
            DOWN = 17, CLOSE = 18, QUEUE = 19, LYR = 20, TIMER = 21, UPLOAD = 22, LINK = 23, CHECK = 24,
            NOTE = 25, SET = 26, TRASH = 27, SPEED = 28, PHONE = 29, SORT = 30, EDIT = 31, PIN = 32,
            ALBUM = 33, USER = 34, CLOCK = 35, PASTE = 36;

    private final int kind;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    Ic(int kind, int color) {
        this.kind = kind;
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    void setColor(int c) { p.setColor(c); invalidateSelf(); }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        c.save();
        c.translate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
        c.scale(s, s);
        p.setStrokeWidth(1.9f);
        p.setStyle(Paint.Style.STROKE);
        path.reset();
        switch (kind) {
            case HOME:
                path.moveTo(3.5f, 10.5f); path.lineTo(12, 3.5f); path.lineTo(20.5f, 10.5f);
                path.lineTo(20.5f, 20); path.lineTo(14.5f, 20); path.lineTo(14.5f, 14); path.lineTo(9.5f, 14);
                path.lineTo(9.5f, 20); path.lineTo(3.5f, 20); path.close();
                c.drawPath(path, p); break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, p); c.drawLine(15.3f, 15.3f, 20.5f, 20.5f, p); break;
            case LIB:
                c.drawLine(5, 4, 5, 20, p); c.drawLine(10, 4, 10, 20, p);
                path.moveTo(14.2f, 4.6f); path.lineTo(20.2f, 19.4f); c.drawPath(path, p); break;
            case DL:
                c.drawLine(12, 3.5f, 12, 15, p); path.moveTo(7, 10.5f); path.lineTo(12, 15.5f); path.lineTo(17, 10.5f);
                c.drawPath(path, p); c.drawLine(4.5f, 20, 19.5f, 20, p); break;
            case UPLOAD:
                c.drawLine(12, 15.5f, 12, 4, p); path.moveTo(7, 8.5f); path.lineTo(12, 3.5f); path.lineTo(17, 8.5f);
                c.drawPath(path, p); c.drawLine(4.5f, 20, 19.5f, 20, p); break;
            case PLAY:
                p.setStyle(Paint.Style.FILL);
                path.moveTo(7, 4.2f); path.lineTo(19.5f, 12); path.lineTo(7, 19.8f); path.close();
                p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1.6f); c.drawPath(path, p); break;
            case PAUSE:
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(new RectF(6, 4.5f, 10, 19.5f), 1.2f, 1.2f, p);
                c.drawRoundRect(new RectF(14, 4.5f, 18, 19.5f), 1.2f, 1.2f, p); break;
            case NEXT:
                p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1.4f);
                path.moveTo(5, 5); path.lineTo(15.5f, 12); path.lineTo(5, 19); path.close(); c.drawPath(path, p);
                c.drawRoundRect(new RectF(17, 5, 19.5f, 19), 1, 1, p); break;
            case PREV:
                p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1.4f);
                path.moveTo(19, 5); path.lineTo(8.5f, 12); path.lineTo(19, 19); path.close(); c.drawPath(path, p);
                c.drawRoundRect(new RectF(4.5f, 5, 7, 19), 1, 1, p); break;
            case SHUF:
                path.moveTo(3.5f, 7); path.lineTo(7.5f, 7); path.cubicTo(12, 7, 12, 17, 16.5f, 17); path.lineTo(20, 17);
                path.moveTo(3.5f, 17); path.lineTo(7.5f, 17); path.cubicTo(9.5f, 17, 10.4f, 15.2f, 11.2f, 13.4f);
                path.moveTo(12.8f, 10.6f); path.cubicTo(13.6f, 8.8f, 14.5f, 7, 16.5f, 7); path.lineTo(20, 7);
                path.moveTo(17.5f, 4.5f); path.lineTo(20.2f, 7); path.lineTo(17.5f, 9.5f);
                path.moveTo(17.5f, 14.5f); path.lineTo(20.2f, 17); path.lineTo(17.5f, 19.5f);
                c.drawPath(path, p); break;
            case REP:
            case REP1:
                path.moveTo(4, 12); path.lineTo(4, 10); path.cubicTo(4, 8, 5.5f, 6.5f, 7.5f, 6.5f); path.lineTo(19, 6.5f);
                path.moveTo(16.5f, 4); path.lineTo(19.2f, 6.5f); path.lineTo(16.5f, 9);
                path.moveTo(20, 12); path.lineTo(20, 14); path.cubicTo(20, 16, 18.5f, 17.5f, 16.5f, 17.5f); path.lineTo(5, 17.5f);
                path.moveTo(7.5f, 15); path.lineTo(4.8f, 17.5f); path.lineTo(7.5f, 20);
                c.drawPath(path, p);
                if (kind == REP1) {
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(12, 12, 3.6f, p);
                }
                break;
            case HEART:
            case HEART_F:
                path.moveTo(12, 20.3f);
                path.cubicTo(5, 15.5f, 2.6f, 12, 2.6f, 8.6f);
                path.cubicTo(2.6f, 5.7f, 4.8f, 3.7f, 7.4f, 3.7f);
                path.cubicTo(9.3f, 3.7f, 11, 4.8f, 12, 6.4f);
                path.cubicTo(13, 4.8f, 14.7f, 3.7f, 16.6f, 3.7f);
                path.cubicTo(19.2f, 3.7f, 21.4f, 5.7f, 21.4f, 8.6f);
                path.cubicTo(21.4f, 12, 19, 15.5f, 12, 20.3f);
                path.close();
                if (kind == HEART_F) p.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(path, p); break;
            case MORE:
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(5.5f, 12, 1.7f, p); c.drawCircle(12, 12, 1.7f, p); c.drawCircle(18.5f, 12, 1.7f, p); break;
            case PLUS:
                c.drawLine(12, 4.5f, 12, 19.5f, p); c.drawLine(4.5f, 12, 19.5f, 12, p); break;
            case BACK:
                path.moveTo(15, 4.5f); path.lineTo(7.5f, 12); path.lineTo(15, 19.5f); c.drawPath(path, p); break;
            case DOWN:
                path.moveTo(5, 9); path.lineTo(12, 16); path.lineTo(19, 9); c.drawPath(path, p); break;
            case CLOSE:
                c.drawLine(6, 6, 18, 18, p); c.drawLine(18, 6, 6, 18, p); break;
            case QUEUE:
                c.drawLine(4, 6, 20, 6, p); c.drawLine(4, 11, 20, 11, p); c.drawLine(4, 16, 12, 16, p);
                p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1.2f);
                path.moveTo(15, 14); path.lineTo(20, 17); path.lineTo(15, 20); path.close(); c.drawPath(path, p); break;
            case LYR:
                c.drawRoundRect(new RectF(3.5f, 4, 20.5f, 17.5f), 3, 3, p);
                c.drawLine(7.5f, 9, 16.5f, 9, p); c.drawLine(7.5f, 12.8f, 13, 12.8f, p);
                path.moveTo(8, 17.5f); path.lineTo(8, 21); path.lineTo(12, 17.5f); c.drawPath(path, p); break;
            case TIMER:
            case CLOCK:
                c.drawCircle(12, 13, 7.5f, p); c.drawLine(12, 13, 12, 9, p);
                if (kind == TIMER) c.drawLine(9.5f, 2.8f, 14.5f, 2.8f, p); else c.drawLine(12, 13, 15, 15, p);
                break;
            case LINK:
                path.moveTo(10, 14); path.lineTo(14, 10); c.drawPath(path, p);
                c.drawRoundRect(new RectF(2.8f, 11.2f, 12.8f, 18.2f), 3.5f, 3.5f, p);
                c.save(); c.rotate(-45, 12, 12); c.restore();
                c.drawRoundRect(new RectF(11.2f, 5.8f, 21.2f, 12.8f), 3.5f, 3.5f, p); break;
            case CHECK:
                path.moveTo(4.5f, 12.5f); path.lineTo(9.5f, 17.5f); path.lineTo(19.5f, 6.5f); c.drawPath(path, p); break;
            case NOTE:
                c.drawLine(9, 17, 9, 4.5f, p); path.moveTo(9, 4.5f); path.lineTo(19, 3); path.lineTo(19, 15.5f);
                c.drawPath(path, p); c.drawCircle(6.5f, 17.5f, 2.6f, p); c.drawCircle(16.5f, 16, 2.6f, p); break;
            case SET:
                c.drawLine(4, 7, 20, 7, p); c.drawLine(4, 12, 20, 12, p); c.drawLine(4, 17, 20, 17, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(9, 7, 2.4f, p); c.drawCircle(15.5f, 12, 2.4f, p); c.drawCircle(7.5f, 17, 2.4f, p); break;
            case TRASH:
                c.drawLine(4, 6.5f, 20, 6.5f, p); path.moveTo(9.5f, 6.5f); path.lineTo(9.5f, 4); path.lineTo(14.5f, 4);
                path.lineTo(14.5f, 6.5f); path.moveTo(6, 6.5f); path.lineTo(7, 20); path.lineTo(17, 20); path.lineTo(18, 6.5f);
                c.drawPath(path, p); break;
            case SPEED:
                path.addArc(new RectF(3.5f, 5, 20.5f, 22), 180, 180); c.drawPath(path, p);
                c.drawLine(12, 13.5f, 16, 9.5f, p); break;
            case PHONE:
                c.drawRoundRect(new RectF(6.5f, 2.8f, 17.5f, 21.2f), 2.6f, 2.6f, p); c.drawLine(10.5f, 18, 13.5f, 18, p); break;
            case SORT:
                c.drawLine(4, 7, 20, 7, p); c.drawLine(7, 12, 17, 12, p); c.drawLine(10, 17, 14, 17, p); break;
            case EDIT:
                path.moveTo(4, 20); path.lineTo(4.5f, 16); path.lineTo(15.5f, 5); path.lineTo(19, 8.5f); path.lineTo(8, 19.5f);
                path.close(); c.drawPath(path, p); break;
            case PIN:
                path.moveTo(12, 21); path.cubicTo(7, 15, 5.5f, 12.5f, 5.5f, 9.5f); path.cubicTo(5.5f, 5.8f, 8.4f, 3, 12, 3);
                path.cubicTo(15.6f, 3, 18.5f, 5.8f, 18.5f, 9.5f); path.cubicTo(18.5f, 12.5f, 17, 15, 12, 21); c.drawPath(path, p); break;
            case ALBUM:
                c.drawCircle(12, 12, 8.5f, p); c.drawCircle(12, 12, 2.4f, p); break;
            case USER:
                c.drawCircle(12, 8.5f, 4, p); path.moveTo(4.5f, 20.5f); path.cubicTo(5.5f, 16, 8.5f, 14.5f, 12, 14.5f);
                path.cubicTo(15.5f, 14.5f, 18.5f, 16, 19.5f, 20.5f); c.drawPath(path, p); break;
            case PASTE:
                c.drawRoundRect(new RectF(5, 5, 19, 21), 2.5f, 2.5f, p);
                c.drawRoundRect(new RectF(9, 3, 15, 7), 1.5f, 1.5f, p); c.drawLine(8.5f, 12, 15.5f, 12, p);
                c.drawLine(8.5f, 16, 13, 16, p); break;
        }
        c.restore();
    }

    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
