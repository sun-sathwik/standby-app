package com.sath.aura;

import org.json.JSONException;
import org.json.JSONObject;

final class Song {
    static final int DOWNLOADED = 0, UPLOADED = 1, ON_PHONE = 2;

    String id, title, artist, album, genre, src;
    int year, origin;
    long duration, added, likedAt, lastPlayed;
    int plays;
    boolean liked;

    boolean isUri() { return src != null && src.startsWith("content:"); }

    /** Every artist credited on the track ("A, B & C feat. D" gives four). */
    String[] artists() {
        String a = artist == null ? "" : artist;
        String[] parts = a.split("\\s*(,|&|;|/| feat\\.? | ft\\.? | x )\\s*");
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String p : parts) if (!p.trim().isEmpty()) out.add(p.trim());
        if (out.isEmpty()) out.add("Unknown artist");
        return out.toArray(new String[0]);
    }

    String originLabel() {
        switch (origin) {
            case UPLOADED: return "Uploaded";
            case ON_PHONE: return "On this phone";
            default: return "Downloaded";
        }
    }

    JSONObject json() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id); o.put("t", title); o.put("a", artist); o.put("al", album); o.put("g", genre);
        o.put("s", src); o.put("y", year); o.put("o", origin); o.put("d", duration); o.put("ad", added);
        o.put("la", likedAt); o.put("lp", lastPlayed); o.put("p", plays); o.put("l", liked);
        return o;
    }

    static Song from(JSONObject o) {
        Song s = new Song();
        s.id = o.optString("id"); s.title = o.optString("t"); s.artist = o.optString("a");
        s.album = o.optString("al"); s.genre = o.optString("g", ""); s.src = o.optString("s");
        s.year = o.optInt("y"); s.origin = o.optInt("o"); s.duration = o.optLong("d"); s.added = o.optLong("ad");
        s.likedAt = o.optLong("la"); s.lastPlayed = o.optLong("lp"); s.plays = o.optInt("p"); s.liked = o.optBoolean("l");
        return s;
    }
}
