package com.sath.aura;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers shared by every screen. */
final class U {
    static final int BG = 0xFF07070D;
    static final int INK = 0xFFF6F5FB;
    static final int DIM = 0xFFA7A6B8;
    static final int FAINT = 0x66FFFFFF;
    static final int ACCENT = 0xFFC79BFF;   // soft violet
    static final int GREEN = 0xFF1ED760;    // classic theme accent
    static final int CLASSIC_BG = 0xFF121212;
    /** true = Liquid glass theme, false = Classic dark (flat). */
    static boolean GLASS = true;
    static final int ACCENT2 = 0xFF7FD8FF;  // ice blue

    static final Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);

    static final Handler MAIN = new Handler(Looper.getMainLooper());
    static float density = 3f;

    static void init(Context c) { density = c.getResources().getDisplayMetrics().density; }

    static int dp(float v) { return Math.round(v * density); }

    static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView line(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = text(c, s, sp, color, tf);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    static LinearLayout.LayoutParams lpm(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    static FrameLayout.LayoutParams flp(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    static void round(View v, float r) {
        final float rr = r;
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rr);
            }
        });
        v.setClipToOutline(true);
    }

    static ImageView icon(Context c, int kind, int color, int sizeDp, int padDp) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Ic(kind, color));
        int p = dp(padDp);
        iv.setPadding(p, p, p, p);
        iv.setLayoutParams(lp(dp(sizeDp), dp(sizeDp)));
        press(iv);
        return iv;
    }

    /** Springy shrink while pressed, like a glass button giving way. */
    @SuppressLint("ClickableViewAccessibility")
    static void press(View v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(220).start();
                    break;
            }
            return false;
        });
    }

    static String time(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        long h = s / 3600;
        if (h > 0) return String.format(java.util.Locale.US, "%d:%02d:%02d", h, (s / 60) % 60, s % 60);
        return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    static String longTime(long ms) {
        long min = ms / 60000;
        if (min < 60) return min + " min";
        return (min / 60) + " hr " + (min % 60) + " min";
    }

    static String bytes(long b) {
        if (b < 0) return "";
        if (b < 1024 * 1024) return (b / 1024) + " KB";
        return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0);
    }

    /** A stable, pleasant colour from any text. */
    static int hue(String seed, float sat, float val) {
        int h = seed == null ? 0 : seed.hashCode();
        float hue = ((h & 0x7fffffff) % 360);
        return Color.HSVToColor(new float[]{hue, sat, val});
    }

    static int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    static int mix(int a, int b, float t) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        return Color.rgb((int) (ar + (Color.red(b) - ar) * t), (int) (ag + (Color.green(b) - ag) * t),
                (int) (ab + (Color.blue(b) - ab) * t));
    }

    static String plural(int n, String one) { return n + " " + one + (n == 1 ? "" : "s"); }
}
