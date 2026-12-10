package com.sath.aura;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;

import java.util.HashMap;
import java.util.Map;

/** Home-screen widgets: "Now playing" (small, wide, large as you resize it) and the "Quick play" strip. */
public class AuraWidget extends AppWidgetProvider {
    private static String lastSig;
    private static String artFor;
    private static Bitmap art;

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { push(c, true); }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { push(c, true); }

    /** Redraws every widget; cheap to call often, it only sends changes. */
    static void push(final Context c, boolean force) {
        final Context app = c.getApplicationContext();
        if (Art.ctx == null) Art.ctx = app;
        AppWidgetManager m = AppWidgetManager.getInstance(app);
        int[] now = m.getAppWidgetIds(new ComponentName(app, AuraWidget.class));
        int[] quick = m.getAppWidgetIds(new ComponentName(app, Quick.class));
        if (now.length == 0 && quick.length == 0) return;
        Player p = Player.get(app);
        if (p.cur() == null) p.restore();
        final Song s = p.cur();
        boolean playing = p.isPlaying() || (p.wantPlay && !p.prepared);
        boolean glass = app.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean(MainActivity.THEME_KEY, true);
        if (s != null && !s.id.equals(artFor)) {
            artFor = s.id;
            art = null;
            final String want = s.id;
            Art.load(s, 400, b -> {
                if (!want.equals(artFor)) return;
                art = rounded(b != null ? b : coverFor(s), 28);
                push(app, true);
            });
        }
        String sig = (s == null ? "-" : s.id + s.liked + s.title + s.artist) + playing + glass + (art != null);
        if (!force && sig.equals(lastSig)) return;
        lastSig = sig;
        for (int id : now) {
            try { m.updateAppWidget(id, nowViews(app, m, id, s, playing, glass)); } catch (Exception ignored) { }
        }
        for (int id : quick) {
            try { m.updateAppWidget(id, quickViews(app, glass)); } catch (Exception ignored) { }
        }
    }

    private static RemoteViews nowViews(Context c, AppWidgetManager m, int id, Song s, boolean playing, boolean glass) {
        if (Build.VERSION.SDK_INT >= 31) {
            Map<SizeF, RemoteViews> map = new HashMap<>();
            map.put(new SizeF(100f, 100f), views(c, R.layout.widget_small, s, playing, glass));
            map.put(new SizeF(240f, 100f), views(c, R.layout.widget_wide, s, playing, glass));
            map.put(new SizeF(220f, 250f), views(c, R.layout.widget_large, s, playing, glass));
            return new RemoteViews(map);
        }
        Bundle o = m.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
        int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110);
        int layout = w < 200 ? R.layout.widget_small : h >= 240 ? R.layout.widget_large : R.layout.widget_wide;
        return views(c, layout, s, playing, glass);
    }

    /** For the in-app preview: what a widget of this layout shows right now. */
    /** Sets the current cover from art already loaded by the app. */
    static void useArt(Song s, Bitmap b) {
        if (s == null) return;
        artFor = s.id;
        art = rounded(b != null ? b : coverFor(s), 28);
    }

    static RemoteViews preview(Context c, int layout) {
        Player p = Player.get(c);
        boolean glass = U.GLASS;
        if (layout == R.layout.widget_quick) return quickViews(c, glass);
        return views(c, layout, p.cur(), p.isPlaying(), glass);
    }

    static RemoteViews views(Context c, int layout, Song s, boolean playing, boolean glass) {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        int accent = glass ? U.ACCENT : U.GREEN;
        v.setInt(R.id.w_root, "setBackgroundResource", glass ? R.drawable.w_glass : R.drawable.w_classic);
        if (art != null && s != null) v.setImageViewBitmap(R.id.w_art, art);
        else v.setImageViewBitmap(R.id.w_art, rounded(coverFor(s), 28));
        boolean hasText = layout != R.layout.widget_small;
        if (hasText) {
            v.setTextViewText(R.id.w_title, s == null ? "Aura" : s.title);
            v.setTextViewText(R.id.w_artist, s == null ? "Tap play to shuffle your music" : s.artist);
            v.setImageViewResource(R.id.w_like, s != null && s.liked ? R.drawable.n_heart_f : R.drawable.n_heart);
            v.setInt(R.id.w_like, "setColorFilter", s != null && s.liked ? accent : 0xFFFFFFFF);
            v.setOnClickPendingIntent(R.id.w_like, service(c, "like", 14));
            v.setOnClickPendingIntent(R.id.w_prev, service(c, "prev", 11));
            v.setOnClickPendingIntent(R.id.w_next, service(c, "next", 13));
        }
        if (layout == R.layout.widget_large) {
            v.setOnClickPendingIntent(R.id.w_shuffle, service(c, "shuffleLiked", 15));
        }
        v.setImageViewResource(R.id.w_play, playing ? R.drawable.n_pause_dark : R.drawable.n_play_dark);
        v.setInt(R.id.w_play, "setBackgroundResource", glass ? R.drawable.w_btn : R.drawable.w_btn);
        if (!glass) v.setInt(R.id.w_play, "setColorFilter", 0xFF000000);
        v.setOnClickPendingIntent(R.id.w_play, service(c, "toggle", 12));
        PendingIntent open = activity(c, 20, new Intent(c, MainActivity.class).putExtra("nowPlaying", s != null));
        v.setOnClickPendingIntent(R.id.w_root, open);
        v.setOnClickPendingIntent(R.id.w_art, open);
        return v;
    }

    private static RemoteViews quickViews(Context c, boolean glass) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_quick);
        v.setInt(R.id.w_root, "setBackgroundResource", glass ? R.drawable.w_glass : R.drawable.w_classic);
        int pill = glass ? R.drawable.w_pill : R.drawable.w_pill_classic;
        v.setInt(R.id.q_liked, "setBackgroundResource", pill);
        v.setInt(R.id.q_shuffle, "setBackgroundResource", pill);
        v.setInt(R.id.q_dl, "setBackgroundResource", pill);
        v.setInt(R.id.q_liked_ic, "setColorFilter", glass ? U.ACCENT : U.GREEN);
        v.setOnClickPendingIntent(R.id.q_liked, service(c, "shuffleLiked", 30));
        v.setOnClickPendingIntent(R.id.q_shuffle, service(c, "shuffleAll", 31));
        v.setOnClickPendingIntent(R.id.q_dl, activity(c, 32, new Intent(c, MainActivity.class).putExtra("tab", 3)));
        return v;
    }

    private static PendingIntent service(Context c, String action, int code) {
        Intent i = new Intent(c, PlaybackService.class).setAction(action);
        return PendingIntent.getForegroundService(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent activity(Context c, int code, Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Bitmap coverFor(Song s) {
        Bitmap b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Art.Cover cv = s == null ? new Art.Cover(0xFF5A3BDA, 0xFF2E7BD6, null, Ic.NOTE) : new Art.Cover(s.album + s.artist, null, Ic.NOTE);
        cv.setBounds(0, 0, 300, 300);
        cv.draw(c);
        return b;
    }

    /** Widgets can't round images on older Android, so the corners are cut into the bitmap. */
    private static Bitmap rounded(Bitmap src, float radiusPx) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        float r = radiusPx * w / 300f;
        c.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
        return out;
    }

    /** The Quick play strip: Liked Songs, Shuffle, Add music. */
    public static class Quick extends AppWidgetProvider {
        @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { push(c, true); }
    }
}
