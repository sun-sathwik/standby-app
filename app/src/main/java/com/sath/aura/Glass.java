package com.sath.aura;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.widget.FrameLayout;

import java.util.ArrayList;

/**
 * "Liquid glass": a frosted, slightly magnifying pane with a bright rim of light along its top edge.
 * {@link Pane} blurs whatever is behind it live (Android 12+); {@link Bg} is the static tile used inside lists.
 */
final class Glass {
    static final ArrayList<Pane> LIVE = new ArrayList<>();

    static void invalidateAll() { for (Pane g : LIVE) g.invalidate(); }

    /** Shared rim + sheen painter. */
    static final class Look {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG),
                rim = new Paint(Paint.ANTI_ALIAS_FLAG), inner = new Paint(Paint.ANTI_ALIAS_FLAG);
        int tint;
        float strength;
        int lastH = -1, lastW = -1;

        Look(int tint, float strength) {
            this.tint = tint; this.strength = strength;
            rim.setStyle(Paint.Style.STROKE);
            inner.setStyle(Paint.Style.STROKE);
        }

        void size(int w, int h) {
            if (w == lastW && h == lastH) return;
            lastW = w; lastH = h;
            int a = (int) (strength * 255);
            sheen.setShader(new LinearGradient(0, 0, w * 0.55f, h, U.alpha(0xFFFFFF, (int) (a * 0.20f)),
                    0x00FFFFFF, Shader.TileMode.CLAMP));
            rim.setStrokeWidth(U.dp(1.1f));
            rim.setShader(new LinearGradient(0, 0, 0, h, new int[]{U.alpha(0xFFFFFF, Math.min(255, (int) (a * 0.85f))),
                    U.alpha(0xFFFFFF, (int) (a * 0.12f)), U.alpha(0xFFFFFF, (int) (a * 0.32f))},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            inner.setStrokeWidth(U.dp(2.5f));
            inner.setShader(new LinearGradient(0, 0, 0, Math.min(h, U.dp(26)), U.alpha(0xFFFFFF, (int) (a * 0.16f)),
                    0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        void draw(Canvas c, RectF r, float rad) {
            fill.setColor(tint);
            if (!U.GLASS) { // classic: flat, no rim of light
                if (Color.alpha(tint) > 0) c.drawRoundRect(r, rad, rad, fill);
                return;
            }
            c.drawRoundRect(r, rad, rad, fill);
            c.drawRoundRect(r, rad, rad, sheen);
            float i = U.dp(1.6f);
            RectF ir = new RectF(r.left + i, r.top + i, r.right - i, r.bottom - i);
            c.drawRoundRect(ir, Math.max(0, rad - i), Math.max(0, rad - i), inner);
            float h = rim.getStrokeWidth() / 2f;
            RectF rr = new RectF(r.left + h, r.top + h, r.right - h, r.bottom - h);
            c.drawRoundRect(rr, rad, rad, rim);
        }
    }

    /** A glass tile for cards and buttons that sit on the soft background. */
    static final class Bg extends Drawable {
        final Look look;
        float radius;

        Bg(float radiusDp, int tint, float strength) {
            radius = U.dp(radiusDp);
            look = new Look(tint, strength);
        }

        static Bg card() { return new Bg(18, 0x1AFFFFFF, 0.9f); }

        static Bg pill() { return new Bg(100, 0x1FFFFFFF, 1f); }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            look.size(b.width(), b.height());
            c.save();
            c.translate(b.left, b.top);
            look.draw(c, new RectF(0, 0, b.width(), b.height()), Math.min(radius, b.height() / 2f));
            c.restore();
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A glass panel that frosts and gently magnifies the live content behind it. */
    static final class Pane extends FrameLayout {
        android.view.View source;
        float radius;
        final Look look;
        final int fallbackTint;
        private RenderNode node;
        private final int[] me = new int[2], src = new int[2];
        private final Path clip = new Path();
        private final RectF rect = new RectF();
        private float blur = 26f;
        private float lens = 1.06f;
        private boolean broken;
        /** What the panel looks like in the classic theme. */
        android.graphics.drawable.Drawable flat;

        Pane(Context c, android.view.View source, float radiusDp, int tint, float strength) {
            super(c);
            this.source = source;
            this.radius = U.dp(radiusDp);
            this.look = new Look(tint, strength);
            this.fallbackTint = U.mix(0xFF0B0B14, tint | 0xFF000000, 0.08f) & 0xEBFFFFFF;
            setWillNotDraw(false);
            setClipToPadding(false);
        }

        void setBlur(float dp) { blur = dp; }
        void setLens(float l) { lens = l; }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); LIVE.add(this); }
        @Override protected void onDetachedFromWindow() { LIVE.remove(this); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            float rad = Math.min(radius, h / 2f);
            rect.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(rect, rad, rad, Path.Direction.CW);
            look.size(w, h);
            if (!U.GLASS) {
                if (flat != null) { flat.setBounds(0, 0, w, h); flat.draw(c); }
                else {
                    look.fill.setColor(0xFF242424);
                    c.drawRoundRect(rect, rad, rad, look.fill);
                }
                return;
            }
            c.save();
            c.clipPath(clip);
            boolean drew = false;
            if (Build.VERSION.SDK_INT >= 31 && source != null && !broken && c.isHardwareAccelerated()) {
                try {
                    if (node == null) node = new RenderNode("glass");
                    getLocationInWindow(me);
                    source.getLocationInWindow(src);
                    node.setPosition(0, 0, w, h);
                    node.setRenderEffect(RenderEffect.createBlurEffect(U.dp(blur), U.dp(blur), Shader.TileMode.CLAMP));
                    RecordingCanvas rc = node.beginRecording(w, h);
                    rc.scale(1f / lens, 1f / lens, w / 2f, h / 2f);
                    rc.translate(src[0] - me[0], src[1] - me[1]);
                    source.draw(rc);
                    node.endRecording();
                    c.drawRenderNode(node);
                    drew = true;
                } catch (Throwable t) {
                    broken = true;
                }
            }
            if (!drew) c.drawColor(fallbackTint);
            c.restore();
            look.draw(c, rect, rad);
        }
    }

    private Glass() { }
}
