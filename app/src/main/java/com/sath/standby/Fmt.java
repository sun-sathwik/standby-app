package com.sath.standby;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

final class Fmt {
    private Fmt() {}

    static String two(long n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    static Calendar at(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        return k;
    }

    /** [time, am/pm] — am/pm is empty in 24-hour mode */
    static String[] hm(Context c, Calendar k) {
        int h = k.get(Calendar.HOUR_OF_DAY), m = k.get(Calendar.MINUTE);
        if (Prefs.h24(c)) return new String[]{two(h) + ":" + two(m), ""};
        String ap = h < 12 ? "AM" : "PM";
        h = h % 12;
        if (h == 0) h = 12;
        return new String[]{h + ":" + two(m), ap};
    }

    static String hmS(Context c, long t) {
        String[] s = hm(c, at(t));
        return s[1].isEmpty() ? s[0] : s[0] + " " + s[1];
    }

    static int key(Calendar k) {
        return k.get(Calendar.YEAR) * 10000 + (k.get(Calendar.MONTH) + 1) * 100 + k.get(Calendar.DAY_OF_MONTH);
    }

    static int key(long t) {
        return key(at(t));
    }

    static String weekday(Calendar k) {
        return k.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.getDefault());
    }

    static String month(Calendar k) {
        return k.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.getDefault());
    }

    static String dayMonth(Calendar k) {
        return k.get(Calendar.DAY_OF_MONTH) + " " + month(k);
    }

    /** "Today", "Tomorrow" or e.g. "Mon 23 Nov" */
    static String dayLabel(long t, long now) {
        int k = key(t), today = key(now);
        Calendar tm = at(now);
        tm.add(Calendar.DAY_OF_MONTH, 1);
        if (k == today) return "Today";
        if (k == key(tm)) return "Tomorrow";
        return new SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(at(t).getTime());
    }

    static String dur(long ms) {
        long s = (ms + 999) / 1000;
        long h = s / 3600, m = s % 3600 / 60;
        return (h > 0 ? h + ":" + two(m) : two(m)) + ":" + two(s % 60);
    }

    static String sw(long ms) {
        long m = ms / 60000, s = ms % 60000 / 1000, cs = ms % 1000 / 10;
        return (m > 59 ? (m / 60) + ":" + two(m % 60) : two(m)) + ":" + two(s) + "." + two(cs);
    }
}
