package com.sath.standby;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;

/** Shared timer and stopwatch state, kept across restarts. */
final class Timers {
    static long dur = 300000, left = 300000, end;
    static boolean run, ringing;
    static long ringAt;

    static long swAcc, swStart;
    static boolean swRun;
    static final ArrayList<Long> laps = new ArrayList<>();

    private static boolean loaded;

    private Timers() {}

    static void load(Context c) {
        if (loaded) return;
        loaded = true;
        SharedPreferences s = Prefs.sp(c);
        dur = s.getLong("t_dur", 300000);
        left = s.getLong("t_left", dur);
        end = s.getLong("t_end", 0);
        run = s.getBoolean("t_run", false);
        swAcc = s.getLong("sw_acc", 0);
        swStart = s.getLong("sw_start", 0);
        swRun = s.getBoolean("sw_run", false);
    }

    static void save(Context c) {
        Prefs.sp(c).edit()
                .putLong("t_dur", dur).putLong("t_left", left).putLong("t_end", end).putBoolean("t_run", run)
                .putLong("sw_acc", swAcc).putLong("sw_start", swStart).putBoolean("sw_run", swRun)
                .apply();
    }

    static long timerLeft(long now) {
        return run ? Math.max(0, end - now) : left;
    }

    static void toggleTimer(Context c) {
        long now = System.currentTimeMillis();
        if (run) {
            left = Math.max(0, end - now);
            run = false;
        } else {
            if (left <= 0) left = dur;
            if (left <= 0) return; // nothing set on the wheels
            end = now + left;
            run = true;
        }
        save(c);
    }

    static void resetTimer(Context c) {
        run = false;
        left = dur;
        save(c);
    }

    static void setDuration(Context c, long d) {
        if (run) return;
        dur = Math.max(0, Math.min(d, 24L * 3600000 - 1000));
        left = dur;
        save(c);
    }

    /** Returns true when the timer has just finished. */
    static boolean check(Context c, long now) {
        if (run && now >= end) {
            run = false;
            left = dur;
            save(c);
            if (now - end < 120000) { // don't ring for a timer that ended long ago while the app was closed
                ringing = true;
                ringAt = now;
                Alarm.start(c);
                return true;
            }
        }
        if (ringing && now - ringAt > 120000) stopRing(c);
        return false;
    }

    static void stopRing(Context c) {
        ringing = false;
        left = dur;
        save(c);
        Alarm.stop();
    }

    static long stopwatch(long now) {
        return swAcc + (swRun ? now - swStart : 0);
    }

    static void toggleStopwatch(Context c) {
        long now = System.currentTimeMillis();
        if (swRun) {
            swAcc += now - swStart;
            swRun = false;
        } else {
            swStart = now;
            swRun = true;
        }
        save(c);
    }

    static void lapOrReset(Context c) {
        long now = System.currentTimeMillis();
        if (swRun) {
            laps.add(stopwatch(now));
        } else {
            swAcc = 0;
            laps.clear();
        }
        save(c);
    }
}
