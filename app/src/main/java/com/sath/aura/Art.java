package com.sath.aura;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Album art from the song files, with generated gradient covers when a song has none. */
final class Art {
    static Context ctx;
    static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(48 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    static final HashSet<String> NONE = new HashSet<>();
    static final HashMap<String, Integer> COLORS = new HashMap<>();
    static final ExecutorService EX = Executors.newFixedThreadPool(2);

    interface Got { void got(Bitmap b); }

    static void into(final ImageView iv, final Song s, final int px) {
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final String key = s.id + "@" + bucket(px);
        iv.setTag(key);
        Bitmap b = CACHE.get(key);
        if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(new Cover(s.album + s.artist, null, Ic.NOTE));
        if (NONE.contains(s.id)) return;
        load(s, px, bm -> { if (bm != null && key.equals(iv.getTag())) iv.setImageBitmap(bm); });
    }

    static void load(final Song s, int px, final Got cb) {
        final int size = bucket(px);
        final String key = s.id + "@" + size;
        Bitmap b = CACHE.get(key);
        if (b != null) { cb.got(b); return; }
        if (NONE.contains(s.id)) { cb.got(null); return; }
        EX.execute(() -> {
            final Bitmap bm = decode(s, size);
            U.MAIN.post(() -> {
                if (bm == null) NONE.add(s.id); else CACHE.put(key, bm);
                cb.got(bm);
            });
        });
    }

    private static int bucket(int px) { return px <= 160 ? 160 : px <= 400 ? 400 : 900; }

    static Bitmap decode(Song s, int size) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (s.isUri()) r.setDataSource(ctx, Uri.parse(s.src)); else r.setDataSource(s.src);
            byte[] pic = r.getEmbeddedPicture();
            if (pic == null) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
            int sample = 1;
            while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= size) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap raw = BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
            if (raw == null) return null;
            int m = Math.min(raw.getWidth(), raw.getHeight());
            Bitmap sq = Bitmap.createBitmap(raw, (raw.getWidth() - m) / 2, (raw.getHeight() - m) / 2, m, m);
            if (m > size) sq = Bitmap.createScaledBitmap(sq, size, size, true);
            return sq;
        } catch (Throwable t) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    /** The main colour of a song's art, used to tint the background. */
    static void color(final Song s, final java.util.function.IntConsumer cb) {
        Integer c = COLORS.get(s.id);
        if (c != null) { cb.accept(c); return; }
        load(s, 160, b -> {
            int col;
            if (b == null) col = U.hue(s.album + s.artist, 0.55f, 0.85f);
            else col = dominant(b);
            COLORS.put(s.id, col);
            cb.accept(col);
        });
    }

    static int dominant(Bitmap b) {
        Bitmap small = Bitmap.createScaledBitmap(b, 24, 24, true);
        float best = -1;
        int bestC = 0xFF7F6FD0;
        long r = 0, g = 0, bl = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
            int c = small.getPixel(x, y);
            r += Color.red(c); g += Color.green(c); bl += Color.blue(c);
            Color.colorToHSV(c, hsv);
            float score = hsv[1] * (0.35f + hsv[2]) * (hsv[2] > 0.18f ? 1 : 0.2f);
            if (score > best) { best = score; bestC = c; }
        }
        Color.colorToHSV(bestC, hsv);
        hsv[1] = Math.max(0.45f, Math.min(0.85f, hsv[1]));
        hsv[2] = Math.max(0.65f, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    /** Generated cover: a deep two-tone gradient with a soft glow and an icon or a word. */
    static final class Cover extends Drawable {
        final int c1, c2;
        final String label;
        final Ic icon;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG),
                tp = new Paint(Paint.ANTI_ALIAS_FLAG);

        Cover(String seed, String label, int iconKind) {
            this(U.hue(seed, 0.62f, 0.78f), U.hue(seed + "~", 0.7f, 0.38f), label, iconKind);
        }

        Cover(int c1, int c2, String label, int iconKind) {
            this.c1 = c1; this.c2 = c2; this.label = label;
            icon = iconKind == 0 ? null : new Ic(iconKind, 0xE6FFFFFF);
            tp.setColor(Color.WHITE);
            tp.setTypeface(U.BOLD);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            p.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, c1, c2, Shader.TileMode.CLAMP));
            c.drawRect(b, p);
            glow.setShader(new RadialGradient(b.left + w * 0.25f, b.top + h * 0.2f, w * 0.8f,
                    0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(b, glow);
            if (label != null) {
                tp.setTextSize(h * 0.13f);
                float x = b.left + w * 0.09f, y = b.bottom - h * 0.1f;
                String[] words = label.split(" ");
                String l1 = label, l2 = null;
                if (words.length > 2 || tp.measureText(label) > w * 0.84f) {
                    int half = (words.length + 1) / 2;
                    l1 = join(words, 0, half); l2 = join(words, half, words.length);
                }
                if (l2 != null) { c.drawText(l1, x, y - h * 0.15f, tp); c.drawText(l2, x, y, tp); }
                else c.drawText(l1, x, y, tp);
            } else if (icon != null) {
                int s = (int) (Math.min(w, h) * 0.36f);
                icon.setBounds(b.centerX() - s / 2, b.centerY() - s / 2, b.centerX() + s / 2, b.centerY() + s / 2);
                icon.draw(c);
            }
            if (label != null && icon != null) {
                int s = (int) (Math.min(w, h) * 0.2f);
                int pad = (int) (w * 0.09f);
                icon.setBounds(b.left + pad, b.top + pad, b.left + pad + s, b.top + pad + s);
                icon.draw(c);
            }
        }

        static String join(String[] w, int a, int z) {
            StringBuilder sb = new StringBuilder();
            for (int i = a; i < z; i++) { if (sb.length() > 0) sb.append(' '); sb.append(w[i]); }
            return sb.toString();
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private Art() { }
}
