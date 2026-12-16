package com.sath.standby;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.provider.CalendarContract;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.DisplayCutout;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Calendar;

/** The whole StandBy screen. Used by both the app and the screen saver. */
public final class StandbyView extends FrameLayout implements SensorEventListener {

    public interface Host {
        void openSettings();
        void requestCalendar();
        void launch(Intent i);
        void onNight(boolean night);
    }

    private final Host host;
    private final FrameLayout content;
    private final LinearLayout widgets;
    private final View spacer;
    private final Stack left, right;
    private final TimerCard.Ringing ringing;
    private final ArrayList<Tick> ticks = new ArrayList<>();
    private final ArrayList<View> cards = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final GestureDetector gestures;
    private final float dens;

    private boolean running, ringShown;
    private float nightF;
    private android.animation.ValueAnimator nightAnim;
    private long lastSec = -1, lastMin = -1, lastCal;
    private int lastDay;
    private int nightState = -1;
    private boolean lightSeen, dark;
    private SensorManager sensors;

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            frame();
            if (running) handler.postDelayed(this, 100);
        }
    };

    private final Runnable calChanged = this::invalidateCards;

    private final Runnable calRefresh = () -> CalRepo.refresh(getContext());

    // Reload as soon as the phone's calendar changes (sync, new event, first load).
    private final ContentObserver calObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            handler.removeCallbacks(calRefresh);
            handler.postDelayed(calRefresh, 1000);
        }
    };

    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (l >= 0 && s > 0) Battery.level = Math.round(l * 100f / s);
            int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            Battery.full = st == BatteryManager.BATTERY_STATUS_FULL;
            Battery.charging = st == BatteryManager.BATTERY_STATUS_CHARGING || (Battery.full && plugged != 0);
            Battery.known = true;
            Battery.chargeMs = -1;
            if (Build.VERSION.SDK_INT >= 28) {
                BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
                if (bm != null) Battery.chargeMs = bm.computeChargeTimeRemaining();
            }
            invalidateCards();
        }
    };

    public StandbyView(Context c, Host host) {
        super(c);
        this.host = host;
        dens = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(0xFF000000);
        Timers.load(c);

        content = new FrameLayout(c);
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        left = new Stack(c, "stackL", false, -1,
                reg(new ClockCards.Analog(c)), reg(new TimerCard(c)), reg(new ClockCards.Digital(c)),
                reg(new ClockCards.World(c)), reg(new ClockCards.BatteryCard(c)));
        right = new Stack(c, "stackR", false, 1,
                reg(new CalCards.Month(c)), reg(new CalCards.UpNext(c)), reg(new TimerCard(c)),
                reg(new ClockCards.BatteryCard(c)), reg(new ClockCards.World(c)));

        widgets = new LinearLayout(c);
        int pd = (int) (8 * dens);
        widgets.setPadding(pd, pd, pd, pd);
        spacer = new View(c);
        widgets.addView(left);
        widgets.addView(spacer);
        widgets.addView(right);
        arrange(true);

        Stack faces = new Stack(c, "face", false, 2,
                reg(new ClockCards.Analog(c)), reg(new ClockCards.BigDigital(c)),
                reg(new ClockCards.Solar(c)), reg(new ClockCards.FloatFace(c)));
        Stack pager = new Stack(c, "page", true, 0, widgets, faces);
        content.addView(pager, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        ringing = reg(new TimerCard.Ringing(c));
        ringing.setVisibility(GONE);
        addView(ringing, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        for (View v : cards) if (v instanceof Card) ((Card) v).host = host;

        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public void onLongPress(MotionEvent e) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                StandbyView.this.host.openSettings();
            }
        });
    }

    private <T extends View> T reg(T v) {
        cards.add(v);
        if (v instanceof Tick) ticks.add((Tick) v);
        return v;
    }

    /** Side by side in landscape, stacked in portrait. */
    private void arrange(boolean horizontal) {
        int g = (int) (6 * dens);
        widgets.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams a = horizontal
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        LinearLayout.LayoutParams b = horizontal
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        left.setLayoutParams(a);
        right.setLayoutParams(b);
        spacer.setLayoutParams(horizontal ? new LinearLayout.LayoutParams(g, 1) : new LinearLayout.LayoutParams(1, g));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        final boolean horizontal = w >= h;
        post(() -> arrange(horizontal));
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        if (Build.VERSION.SDK_INT >= 28) {
            DisplayCutout dc = in.getDisplayCutout();
            if (dc != null) {
                content.setPadding(dc.getSafeInsetLeft(), dc.getSafeInsetTop(), dc.getSafeInsetRight(), dc.getSafeInsetBottom());
            } else {
                content.setPadding(0, 0, 0, 0);
            }
        }
        return super.onApplyWindowInsets(in);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        gestures.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    public void start() {
        if (running) return;
        running = true;
        Context c = getContext();
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(battery, f, Context.RECEIVER_NOT_EXPORTED);
        else c.registerReceiver(battery, f);
        sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor light = sensors != null ? sensors.getDefaultSensor(Sensor.TYPE_LIGHT) : null;
        if (light != null) sensors.registerListener(this, light, SensorManager.SENSOR_DELAY_NORMAL);
        CalRepo.listeners.add(calChanged);
        CalRepo.refresh(c);
        handler.postDelayed(calRefresh, 3000);
        try {
            c.getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, calObserver);
        } catch (Exception ignored) {
        }
        lastCal = System.currentTimeMillis();
        nightState = -1;
        evalNight();
        handler.post(loop);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(loop);
        handler.removeCallbacks(calRefresh);
        try {
            getContext().getContentResolver().unregisterContentObserver(calObserver);
        } catch (Exception ignored) {
        }
        try {
            getContext().unregisterReceiver(battery);
        } catch (Exception ignored) {
        }
        if (sensors != null) sensors.unregisterListener(this);
        CalRepo.listeners.remove(calChanged);
    }

    /** Call after settings change. */
    public void refreshAll() {
        nightState = -1;
        evalNight();
        CalRepo.refresh(getContext());
        invalidateCards();
    }

    void invalidateCards() {
        for (View v : cards) v.invalidate();
    }

    private void frame() {
        long now = System.currentTimeMillis();
        long s = now / 1000;
        boolean sec = s != lastSec;
        lastSec = s;
        Timers.check(getContext(), now);
        if (Timers.ringing != ringShown) {
            ringShown = Timers.ringing;
            ringing.animate().cancel();
            if (ringShown) {
                // fades and grows in; leaves faster than it came
                ringing.setVisibility(VISIBLE);
                ringing.setAlpha(0f);
                ringing.setScaleX(0.98f);
                ringing.setScaleY(0.98f);
                ringing.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(280).setInterpolator(Motion.OUT).start();
            } else {
                ringing.animate().alpha(0f).setDuration(180).setInterpolator(Motion.OUT)
                        .withEndAction(() -> ringing.setVisibility(GONE)).start();
            }
        }
        for (Tick t : ticks) t.tick(now, sec);
        if (sec) {
            long m = now / 60000;
            if (m != lastMin) {
                lastMin = m;
                minute(now);
            }
        }
    }

    private void minute(long now) {
        evalNight();
        // burn-in protection: shift everything by a few pixels each minute
        float r = 3 * dens;
        // drift slowly to the new spot so the shift is never noticed
        content.animate().translationX((float) ((Math.random() * 2 - 1) * r))
                .translationY((float) ((Math.random() * 2 - 1) * r))
                .setDuration(1500).setInterpolator(Motion.IN_OUT).start();
        int day = Fmt.key(now);
        if (day != lastDay || now - lastCal > 5 * 60000) {
            lastDay = day;
            lastCal = now;
            CalRepo.refresh(getContext());
        }
    }

    private void evalNight() {
        String mode = Prefs.night(getContext());
        boolean n;
        if (mode.equals("on")) n = true;
        else if (mode.equals("off")) n = false;
        else if (lightSeen) n = dark;
        else {
            Calendar k = Fmt.at(System.currentTimeMillis());
            int mm = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
            n = mm >= 22 * 60 || mm < 6 * 60 + 30;
        }
        int st = n ? 1 : 0;
        if (st == nightState) return;
        boolean first = nightState == -1;
        nightState = st;
        if (nightAnim != null) nightAnim.cancel();
        float target = n ? 1f : 0f;
        if (first || !Motion.enabled()) {
            applyNight(target);
        } else {
            // a calm fade into (or out of) red, since it happens when the room light changes
            nightAnim = android.animation.ValueAnimator.ofFloat(nightF, target);
            nightAnim.setDuration(700);
            nightAnim.setInterpolator(Motion.IN_OUT);
            nightAnim.addUpdateListener(an -> applyNight((float) an.getAnimatedValue()));
            nightAnim.start();
        }
        host.onNight(n);
    }

    /** f = 0 normal colours, 1 everything dim red, like iPhone Night Mode. */
    private void applyNight(float f) {
        nightF = f;
        if (f <= 0f) {
            content.setLayerType(LAYER_TYPE_NONE, null);
            ringing.setLayerType(LAYER_TYPE_NONE, null);
            return;
        }
        float b = 0.85f;
        float[] red = {
                0.3f * b, 0.59f * b, 0.11f * b, 0, 0,
                0, 0, 0, 0, 0,
                0, 0, 0, 0, 0,
                0, 0, 0, 1, 0};
        float[] m = new float[20];
        for (int i = 0; i < 20; i++) {
            float id = (i == 0 || i == 6 || i == 12 || i == 18) ? 1f : 0f;
            m[i] = id + (red[i] - id) * f;
        }
        Paint lp = new Paint();
        lp.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(m)));
        layer(content, lp);
        layer(ringing, lp);
    }

    private static void layer(View v, Paint lp) {
        if (v.getLayerType() == LAYER_TYPE_HARDWARE) v.setLayerPaint(lp);
        else v.setLayerType(LAYER_TYPE_HARDWARE, lp);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float lux = e.values[0];
        boolean was = dark;
        if (!lightSeen) dark = lux < 5;
        else if (lux < 4) dark = true;
        else if (lux > 15) dark = false;
        boolean first = !lightSeen;
        lightSeen = true;
        if (first || was != dark) evalNight();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
