package com.sath.standby;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads events from the calendars on the phone (Google Calendar syncs into these). */
final class CalRepo {
    static final class Ev {
        long id, begin, end;
        boolean allDay;
        int color;
        String title;
        int k0, k1; // first and last day, as yyyymmdd
    }

    static ArrayList<Ev> events = new ArrayList<>();
    static boolean permitted;
    static final ArrayList<Runnable> listeners = new ArrayList<>();

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private CalRepo() {}

    static void refresh(Context ctx) {
        final Context c = ctx.getApplicationContext();
        permitted = c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        if (!permitted) {
            events = new ArrayList<>();
            notifyListeners();
            return;
        }
        EXEC.execute(() -> {
            final ArrayList<Ev> list = query(c);
            MAIN.post(() -> {
                events = list;
                notifyListeners();
            });
        });
    }

    private static void notifyListeners() {
        for (Runnable r : new ArrayList<>(listeners)) r.run();
    }

    private static ArrayList<Ev> query(Context c) {
        ArrayList<Ev> out = new ArrayList<>();
        Calendar a = Calendar.getInstance();
        a.set(Calendar.DAY_OF_MONTH, 1);
        a.set(Calendar.HOUR_OF_DAY, 0);
        a.set(Calendar.MINUTE, 0);
        a.set(Calendar.SECOND, 0);
        a.set(Calendar.MILLISECOND, 0);
        a.add(Calendar.MONTH, -1);
        Calendar b = (Calendar) a.clone();
        b.add(Calendar.MONTH, 5);

        Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(ub, a.getTimeInMillis());
        ContentUris.appendId(ub, b.getTimeInMillis());
        String[] proj = {
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.DISPLAY_COLOR};
        try (Cursor cur = c.getContentResolver().query(ub.build(), proj,
                CalendarContract.Instances.VISIBLE + "=1", null,
                CalendarContract.Instances.BEGIN + " ASC")) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    Ev e = new Ev();
                    e.id = cur.getLong(0);
                    e.title = cur.isNull(1) ? "" : cur.getString(1).trim();
                    if (e.title.isEmpty()) e.title = "(No title)";
                    long bg = cur.getLong(2), en = cur.getLong(3);
                    e.allDay = cur.getInt(4) == 1;
                    e.color = cur.isNull(5) ? 0xFF64D2FF : (cur.getInt(5) | 0xFF000000);
                    if (e.allDay) {
                        e.begin = utcDayToLocal(bg);
                        e.end = utcDayToLocal(en);
                    } else {
                        e.begin = bg;
                        e.end = en;
                    }
                    e.k0 = Fmt.key(e.begin);
                    e.k1 = Fmt.key(Math.max(e.begin, e.end - 1));
                    out.add(e);
                }
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out, (x, y) -> Long.compare(x.begin, y.begin));
        return out;
    }

    /** All-day events are stored at UTC midnight; move them to local midnight. */
    private static long utcDayToLocal(long utc) {
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.setTimeInMillis(utc);
        Calendar l = Calendar.getInstance();
        l.clear();
        l.set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH));
        return l.getTimeInMillis();
    }

    static boolean has(int key) {
        for (Ev e : events) if (e.k0 <= key && key <= e.k1) return true;
        return false;
    }

    static ArrayList<Ev> on(int key) {
        ArrayList<Ev> r = new ArrayList<>();
        for (Ev e : events) if (e.k0 <= key && key <= e.k1) r.add(e);
        // all-day first, then by start time
        Collections.sort(r, (x, y) -> x.allDay != y.allDay ? (x.allDay ? -1 : 1) : Long.compare(x.begin, y.begin));
        return r;
    }

    static ArrayList<Ev> upcoming(long now, int max) {
        ArrayList<Ev> r = new ArrayList<>();
        for (Ev e : events) {
            if (e.end > now) {
                r.add(e);
                if (r.size() >= max) break;
            }
        }
        return r;
    }

    static Intent viewIntent(Ev e) {
        Intent i = new Intent(Intent.ACTION_VIEW,
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id));
        i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin);
        i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }
}
