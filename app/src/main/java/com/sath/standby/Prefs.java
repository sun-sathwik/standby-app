package com.sath.standby;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final int[] ACC = {0xFFFF9F0A, 0xFFFF453A, 0xFF30D158, 0xFF64D2FF, 0xFFBF5AF2, 0xFFF5F5F7};
    static final String[] ACC_N = {"Orange", "Red", "Green", "Blue", "Purple", "White"};
    static final String[][] ZONES = {
            {"Asia/Kolkata", "New Delhi"}, {"Europe/London", "London"}, {"America/New_York", "New York"},
            {"America/Los_Angeles", "San Francisco"}, {"America/Chicago", "Chicago"}, {"Europe/Paris", "Paris"},
            {"Europe/Berlin", "Berlin"}, {"Asia/Dubai", "Dubai"}, {"Asia/Singapore", "Singapore"},
            {"Asia/Hong_Kong", "Hong Kong"}, {"Asia/Tokyo", "Tokyo"}, {"Australia/Sydney", "Sydney"}};

    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("standby", Context.MODE_PRIVATE);
    }

    static int accentIndex(Context c) {
        int i = sp(c).getInt("acc", 0);
        return Math.max(0, Math.min(ACC.length - 1, i));
    }

    static int accent(Context c) {
        return ACC[accentIndex(c)];
    }

    static boolean h24(Context c) {
        return sp(c).getBoolean("h24", android.text.format.DateFormat.is24HourFormat(c));
    }

    static boolean secs(Context c) {
        return sp(c).getBoolean("secs", true);
    }

    /** "auto", "on" or "off" */
    static String night(Context c) {
        return sp(c).getString("night", "auto");
    }

    static String[] zones(Context c) {
        return sp(c).getString("zones", "Asia/Kolkata,Europe/London,America/New_York").split(",");
    }

    static String zoneName(String id) {
        for (String[] z : ZONES) if (z[0].equals(id)) return z[1];
        int i = id.lastIndexOf('/');
        return id.substring(i + 1).replace('_', ' ');
    }
}
