package com.sath.aura;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** All songs, playlists and downloads, saved as JSON in the app's private storage. */
final class Library {
    static Library I;

    static Library get(Context c) {
        if (I == null) I = new Library(c.getApplicationContext());
        return I;
    }

    static final class Playlist {
        String id, name;
        long created, touched;
        final ArrayList<String> ids = new ArrayList<>();
    }

    static final class Dl {
        String url, name, error;
        volatile long done, total = -1;
        volatile int state; // 0 running, 1 done, 2 failed, 3 cancelled
        volatile boolean cancel;
        Song song;
    }

    /** A group of songs shown as one page: album, artist, mix, playlist. */
    static final class Group {
        final String kind, key, title, sub;
        final List<Song> songs;
        Group(String kind, String key, String title, String sub, List<Song> songs) {
            this.kind = kind; this.key = key; this.title = title; this.sub = sub; this.songs = songs;
        }
    }

    final Context ctx;
    final ArrayList<Song> songs = new ArrayList<>();
    final HashMap<String, Song> byId = new HashMap<>();
    final ArrayList<Playlist> playlists = new ArrayList<>();
    final ArrayList<Dl> downloads = new ArrayList<>();
    final ArrayList<String> searches = new ArrayList<>();
    final ArrayList<String> pinned = new ArrayList<>();
    final ArrayList<String> recents = new ArrayList<>();
    final ArrayList<Runnable> listeners = new ArrayList<>();
    final ArrayList<Runnable> dlListeners = new ArrayList<>();
    final ExecutorService io = Executors.newFixedThreadPool(3);
    final ExecutorService saver = Executors.newSingleThreadExecutor();
    final File musicDir, lyricsDir, dbFile;

    private Library(Context c) {
        ctx = c;
        musicDir = new File(c.getFilesDir(), "music");
        lyricsDir = new File(c.getFilesDir(), "lyrics");
        musicDir.mkdirs();
        lyricsDir.mkdirs();
        dbFile = new File(c.getFilesDir(), "library.json");
        load();
    }

    // ------------------------------------------------------------------ persistence

    private void load() {
        try {
            if (!dbFile.exists()) return;
            String txt = readAll(new java.io.FileInputStream(dbFile));
            JSONObject o = new JSONObject(txt);
            JSONArray a = o.optJSONArray("songs");
            for (int i = 0; a != null && i < a.length(); i++) {
                Song s = Song.from(a.getJSONObject(i));
                if (!s.isUri() && !new File(s.src).exists()) continue;
                songs.add(s);
                byId.put(s.id, s);
            }
            JSONArray p = o.optJSONArray("playlists");
            for (int i = 0; p != null && i < p.length(); i++) {
                JSONObject po = p.getJSONObject(i);
                Playlist pl = new Playlist();
                pl.id = po.optString("id"); pl.name = po.optString("name");
                pl.created = po.optLong("c"); pl.touched = po.optLong("t", pl.created);
                JSONArray ids = po.optJSONArray("ids");
                for (int j = 0; ids != null && j < ids.length(); j++) if (byId.containsKey(ids.getString(j))) pl.ids.add(ids.getString(j));
                playlists.add(pl);
            }
            JSONArray s = o.optJSONArray("searches");
            for (int i = 0; s != null && i < s.length(); i++) searches.add(s.getString(i));
            JSONArray rc = o.optJSONArray("recents");
            for (int i = 0; rc != null && i < rc.length(); i++) recents.add(rc.getString(i));
            JSONArray pn = o.optJSONArray("pinned");
            for (int i = 0; pn != null && i < pn.length(); i++) pinned.add(pn.getString(i));
        } catch (Exception ignored) { }
    }

    void save() {
        final String json;
        try {
            JSONObject o = new JSONObject();
            JSONArray a = new JSONArray();
            for (Song s : songs) a.put(s.json());
            o.put("songs", a);
            JSONArray p = new JSONArray();
            for (Playlist pl : playlists) {
                JSONObject po = new JSONObject();
                po.put("id", pl.id); po.put("name", pl.name); po.put("c", pl.created); po.put("t", pl.touched);
                po.put("ids", new JSONArray(pl.ids));
                p.put(po);
            }
            o.put("playlists", p);
            o.put("searches", new JSONArray(searches));
            o.put("pinned", new JSONArray(pinned));
            o.put("recents", new JSONArray(recents));
            json = o.toString();
        } catch (Exception e) { return; }
        saver.execute(() -> {
            try {
                File tmp = new File(dbFile.getPath() + ".tmp");
                try (FileOutputStream f = new FileOutputStream(tmp)) { f.write(json.getBytes(StandardCharsets.UTF_8)); }
                tmp.renameTo(dbFile);
            } catch (Exception ignored) { }
        });
    }

    void changed() {
        save();
        for (Runnable r : new ArrayList<>(listeners)) r.run();
    }

    void dlChanged() { for (Runnable r : new ArrayList<>(dlListeners)) r.run(); }

    // ------------------------------------------------------------------ adding music

    interface Done { void done(int added, String error); }

    /** Copies picked files into the app so they always play, even if the originals move. */
    void importUris(final List<Uri> uris, final Done cb) {
        io.execute(() -> {
            int ok = 0;
            String err = null;
            ContentResolver cr = ctx.getContentResolver();
            for (Uri u : uris) {
                String name = displayName(u);
                File f = new File(musicDir, UUID.randomUUID() + ext(name, null));
                try (InputStream in = cr.openInputStream(u); OutputStream out = new FileOutputStream(f)) {
                    if (in == null) throw new Exception("Can't open " + name);
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.close();
                    final Song s = fromFile(f, name, Song.UPLOADED);
                    U.MAIN.post(() -> addSong(s));
                    ok++;
                } catch (Exception e) {
                    f.delete();
                    err = e.getMessage();
                }
            }
            final int fok = ok; final String ferr = err;
            U.MAIN.post(() -> { changed(); if (cb != null) cb.done(fok, ferr); });
        });
    }

    /** Finds songs already stored on the phone (needs the music permission). */
    void scanPhone(final Done cb) {
        io.execute(() -> {
            HashSet<String> have = new HashSet<>();
            HashSet<String> same = new HashSet<>();
            for (Song s : new ArrayList<>(songs)) { have.add(s.src); same.add(sameKey(s.title, s.artist, s.duration)); }
            final ArrayList<Song> found = new ArrayList<>();
            String err = null;
            Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] proj = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.YEAR,
                    MediaStore.Audio.Media.DATE_ADDED};
            try (Cursor c = ctx.getContentResolver().query(base, proj,
                    MediaStore.Audio.Media.IS_MUSIC + "!=0 AND " + MediaStore.Audio.Media.DURATION + ">20000",
                    null, MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
                while (c != null && c.moveToNext()) {
                    String uri = ContentUris.withAppendedId(base, c.getLong(0)).toString();
                    if (have.contains(uri)) continue;
                    Song s = new Song();
                    s.id = UUID.randomUUID().toString();
                    s.src = uri;
                    s.title = nz(c.getString(1), "Untitled");
                    String ar = c.getString(2);
                    s.artist = ar == null || ar.equals("<unknown>") ? "Unknown artist" : ar;
                    s.album = nz(c.getString(3), s.title);
                    s.duration = c.getLong(4);
                    s.year = c.getInt(5);
                    s.genre = "";
                    s.origin = Song.ON_PHONE;
                    if (same.contains(sameKey(s.title, s.artist, s.duration))) continue; // already uploaded
                    s.added = System.currentTimeMillis();
                    found.add(s);
                }
            } catch (Exception e) { err = e.getMessage(); }
            final String ferr = err;
            U.MAIN.post(() -> {
                for (Song s : found) addSong(s);
                changed();
                if (cb != null) cb.done(found.size(), ferr);
            });
        });
    }

    static String sameKey(String t, String a, long d) {
        return (t + "|" + a).toLowerCase(Locale.ROOT) + "|" + (d / 2000);
    }

    void addSong(Song s) {
        songs.add(0, s);
        byId.put(s.id, s);
    }

    /** Downloads a direct audio link (an .mp3 URL) into the library. */
    Dl download(String url) {
        final Dl d = new Dl();
        d.url = url.trim();
        d.name = guessName(d.url);
        downloads.add(0, d);
        dlChanged();
        io.execute(() -> runDownload(d));
        return d;
    }

    private void runDownload(final Dl d) {
        File tmp = new File(musicDir, UUID.randomUUID() + ".part");
        HttpURLConnection c = null;
        try {
            URL u = new URL(d.url);
            int code = 0;
            for (int hop = 0; hop < 8; hop++) {
                c = (HttpURLConnection) u.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(20000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) Aura/1.0");
                c.setRequestProperty("Accept", "audio/*,*/*;q=0.8");
                code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (loc == null) break;
                    u = new URL(u, loc);
                    continue;
                }
                break;
            }
            if (code != 200) throw new Exception("The server answered " + code + ". Check the link.");
            String type = c.getContentType() == null ? "" : c.getContentType().toLowerCase(Locale.US);
            if (type.startsWith("text/html") || type.startsWith("application/json"))
                throw new Exception("That link opens a web page, not a song file. Use a direct link that ends in .mp3.");
            String cd = c.getHeaderField("Content-Disposition");
            String fromHeader = cd == null ? null : headerName(cd);
            if (fromHeader != null) d.name = fromHeader;
            else if (!u.getPath().isEmpty()) d.name = guessName(u.toString());
            d.total = c.getContentLengthLong();
            dlPost();
            long last = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (d.cancel) throw new InterruptedException();
                    out.write(buf, 0, n);
                    d.done += n;
                    long now = System.currentTimeMillis();
                    if (now - last > 250) { last = now; dlPost(); }
                }
            }
            if (d.done < 1024) throw new Exception("The file was empty.");
            File f = new File(musicDir, UUID.randomUUID() + ext(d.name, type));
            if (!tmp.renameTo(f)) throw new Exception("Couldn't save the file.");
            final Song s;
            try { s = fromFile(f, d.name, Song.DOWNLOADED); } catch (Exception e) { f.delete(); throw e; }
            U.MAIN.post(() -> {
                addSong(s);
                d.song = s;
                d.state = 1;
                changed();
                dlChanged();
            });
        } catch (InterruptedException e) {
            tmp.delete();
            d.state = 3;
            dlPost();
        } catch (Exception e) {
            tmp.delete();
            d.error = e.getMessage() == null ? "Download failed." : e.getMessage();
            if (e instanceof java.net.UnknownHostException) d.error = "No internet, or the website couldn't be found.";
            d.state = 2;
            dlPost();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void dlPost() { U.MAIN.post(this::dlChanged); }

    Song fromFile(File f, String name, int origin) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            String dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            String hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
            if (dur == null && hasAudio == null) throw new Exception("That file isn't a song Aura can play.");
            Song s = new Song();
            s.id = UUID.randomUUID().toString();
            s.src = f.getAbsolutePath();
            s.origin = origin;
            s.added = System.currentTimeMillis();
            s.duration = dur == null ? 0 : Long.parseLong(dur);
            String base = stripExt(name == null ? "Untitled" : name);
            String guessArtist = null, guessTitle = base;
            int dash = base.indexOf(" - ");
            if (dash > 0) { guessArtist = base.substring(0, dash).trim(); guessTitle = base.substring(dash + 3).trim(); }
            s.title = nz(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), guessTitle);
            String ar = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            if (ar == null) ar = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST);
            s.artist = nz(ar, guessArtist == null ? "Unknown artist" : guessArtist);
            s.album = nz(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), s.title);
            s.genre = nz(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE), "");
            try { s.year = Integer.parseInt(nz(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR), "0").trim()); } catch (Exception ignored) { }
            return s;
        } catch (RuntimeException e) {
            throw new Exception("That file isn't a song Aura can play.");
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    // ------------------------------------------------------------------ editing

    void like(Song s, boolean on) {
        s.liked = on;
        s.likedAt = on ? System.currentTimeMillis() : 0;
        changed();
    }

    void delete(Song s) {
        songs.remove(s);
        byId.remove(s.id);
        for (Playlist p : playlists) p.ids.remove(s.id);
        if (!s.isUri()) new File(s.src).delete();
        new File(lyricsDir, s.id + ".lrc").delete();
        changed();
    }

    void edit(Song s, String title, String artist, String album) {
        if (title != null && !title.trim().isEmpty()) s.title = title.trim();
        if (artist != null && !artist.trim().isEmpty()) s.artist = artist.trim();
        if (album != null && !album.trim().isEmpty()) s.album = album.trim();
        changed();
    }

    Playlist newPlaylist(String name) {
        Playlist p = new Playlist();
        p.id = UUID.randomUUID().toString();
        p.name = name == null || name.trim().isEmpty() ? "My playlist #" + (playlists.size() + 1) : name.trim();
        p.created = p.touched = System.currentTimeMillis();
        playlists.add(0, p);
        changed();
        return p;
    }

    Playlist playlist(String id) {
        for (Playlist p : playlists) if (p.id.equals(id)) return p;
        return null;
    }

    boolean addTo(Playlist p, Song s) {
        if (p.ids.contains(s.id)) return false;
        p.ids.add(s.id);
        p.touched = System.currentTimeMillis();
        changed();
        return true;
    }

    void removeFrom(Playlist p, Song s) { p.ids.remove(s.id); p.touched = System.currentTimeMillis(); changed(); }

    void move(Playlist p, int from, int to) {
        if (to < 0 || to >= p.ids.size()) return;
        String id = p.ids.remove(from);
        p.ids.add(to, id);
        changed();
    }

    void deletePlaylist(Playlist p) { playlists.remove(p); pinned.remove("pl:" + p.id); recents.remove("pl:" + p.id); changed(); }

    void togglePin(String key) {
        if (!pinned.remove(key)) pinned.add(0, key);
        changed();
    }

    /** Remembers which collection you played from, for the Home screen. */
    void touchRecent(String key) {
        recents.remove(key);
        recents.add(0, key);
        while (recents.size() > 12) recents.remove(recents.size() - 1);
        save();
    }

    void addSearch(String q) {
        q = q.trim();
        if (q.isEmpty()) return;
        searches.remove(q);
        searches.add(0, q);
        while (searches.size() > 12) searches.remove(searches.size() - 1);
        save();
    }

    // ------------------------------------------------------------------ lyrics

    String lyrics(Song s) {
        File f = new File(lyricsDir, s.id + ".lrc");
        if (!f.exists()) return null;
        try { return readAll(new java.io.FileInputStream(f)); } catch (Exception e) { return null; }
    }

    void setLyrics(Song s, String text) {
        File f = new File(lyricsDir, s.id + ".lrc");
        if (text == null || text.trim().isEmpty()) { f.delete(); changed(); return; }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(text.getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { }
        changed();
    }

    String readText(Uri u) {
        try (InputStream in = ctx.getContentResolver().openInputStream(u)) { return readAll(in); } catch (Exception e) { return null; }
    }

    // ------------------------------------------------------------------ views of the library

    List<Song> liked() {
        ArrayList<Song> out = new ArrayList<>();
        for (Song s : songs) if (s.liked) out.add(s);
        Collections.sort(out, (a, b) -> Long.compare(b.likedAt, a.likedAt));
        return out;
    }

    List<Song> songsOf(Playlist p) {
        ArrayList<Song> out = new ArrayList<>();
        for (String id : p.ids) { Song s = byId.get(id); if (s != null) out.add(s); }
        return out;
    }

    List<Song> recentlyPlayed(int max) {
        ArrayList<Song> out = new ArrayList<>();
        for (Song s : songs) if (s.lastPlayed > 0) out.add(s);
        Collections.sort(out, (a, b) -> Long.compare(b.lastPlayed, a.lastPlayed));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    List<Song> recentlyAdded(int max) {
        ArrayList<Song> out = new ArrayList<>(songs);
        Collections.sort(out, (a, b) -> Long.compare(b.added, a.added));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    List<Song> onRepeat() {
        ArrayList<Song> out = new ArrayList<>();
        for (Song s : songs) if (s.plays >= 2) out.add(s);
        Collections.sort(out, (a, b) -> Integer.compare(b.plays, a.plays));
        return out.size() > 30 ? new ArrayList<>(out.subList(0, 30)) : out;
    }

    List<Song> stored() {
        ArrayList<Song> out = new ArrayList<>();
        for (Song s : songs) if (!s.isUri()) out.add(s);
        return out;
    }

    LinkedHashMap<String, List<Song>> albums() {
        LinkedHashMap<String, List<Song>> m = new LinkedHashMap<>();
        for (Song s : songs) {
            String k = s.album;
            List<Song> l = m.get(k);
            if (l == null) { l = new ArrayList<>(); m.put(k, l); }
            l.add(s);
        }
        return m;
    }

    LinkedHashMap<String, List<Song>> artists() {
        LinkedHashMap<String, List<Song>> m = new LinkedHashMap<>();
        for (Song s : songs) for (String a : s.artists()) {
            List<Song> l = m.get(a);
            if (l == null) { l = new ArrayList<>(); m.put(a, l); }
            l.add(s);
        }
        return m;
    }

    LinkedHashMap<String, List<Song>> genres() {
        LinkedHashMap<String, List<Song>> m = new LinkedHashMap<>();
        for (Song s : songs) {
            if (s.genre == null || s.genre.trim().isEmpty()) continue;
            String g = s.genre.trim();
            List<Song> l = m.get(g);
            if (l == null) { l = new ArrayList<>(); m.put(g, l); }
            l.add(s);
        }
        return m;
    }

    /** Mixes built from what you listen to: one per favourite artist, padded with similar songs. */
    List<Group> mixes() {
        ArrayList<Group> out = new ArrayList<>();
        final LinkedHashMap<String, List<Song>> art = artists();
        ArrayList<String> names = new ArrayList<>(art.keySet());
        names.remove("Unknown artist");
        final HashMap<String, Integer> score = new HashMap<>();
        for (String n : names) {
            int sc = 0;
            for (Song s : art.get(n)) sc += 2 + s.plays * 3 + (s.liked ? 5 : 0);
            score.put(n, sc);
        }
        Collections.sort(names, (a, b) -> score.get(b) - score.get(a));
        int k = 1;
        for (String n : names) {
            if (out.size() >= 6) break;
            List<Song> mine = art.get(n);
            if (mine.size() < 2 && songs.size() > 12) continue;
            ArrayList<Song> mix = new ArrayList<>(mine);
            HashSet<String> genres = new HashSet<>();
            for (Song s : mine) if (s.genre != null && !s.genre.isEmpty()) genres.add(s.genre);
            ArrayList<Song> others = new ArrayList<>();
            for (Song s : songs) if (!mix.contains(s) && (genres.contains(s.genre) || s.liked)) others.add(s);
            Collections.shuffle(others, new java.util.Random(n.hashCode()));
            for (Song s : others) { if (mix.size() >= 30) break; mix.add(s); }
            Collections.shuffle(mix, new java.util.Random(n.hashCode() * 31L));
            out.add(new Group("mix", "mix:" + n, "Daily Mix " + k++, n + " and more", mix));
        }
        return out;
    }

    List<Song> search(String q, int max) {
        String s = q.toLowerCase(Locale.ROOT).trim();
        ArrayList<Song> out = new ArrayList<>();
        if (s.isEmpty()) return out;
        for (Song x : songs) {
            if (contains(x.title, s) || contains(x.artist, s) || contains(x.album, s) || contains(x.genre, s)) out.add(x);
        }
        Collections.sort(out, Comparator.comparingInt((Song x) -> contains(x.title, s) ? (x.title.toLowerCase(Locale.ROOT).startsWith(s) ? 0 : 1) : 2));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    static boolean contains(String a, String q) { return a != null && a.toLowerCase(Locale.ROOT).contains(q); }

    long totalDuration(List<Song> l) {
        long t = 0;
        for (Song s : l) t += s.duration;
        return t;
    }

    // ------------------------------------------------------------------ helpers

    String displayName(Uri u) {
        try (Cursor c = ctx.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        String p = u.getLastPathSegment();
        return p == null ? "Untitled.mp3" : p;
    }

    static String guessName(String url) {
        try {
            String path = new URL(url).getPath();
            String last = path.substring(path.lastIndexOf('/') + 1);
            last = URLDecoder.decode(last, "UTF-8");
            return last.isEmpty() ? "song.mp3" : last;
        } catch (Exception e) { return "song.mp3"; }
    }

    static String headerName(String cd) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(cd);
        if (!m.find()) return null;
        try { return URLDecoder.decode(m.group(1), "UTF-8"); } catch (Exception e) { return m.group(1); }
    }

    static String ext(String name, String type) {
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        String[] known = {".mp3", ".m4a", ".aac", ".flac", ".ogg", ".opus", ".wav", ".mp4", ".webm", ".amr", ".3gp"};
        for (String k : known) if (n.endsWith(k)) return k;
        if (type != null) {
            if (type.contains("mpeg")) return ".mp3";
            if (type.contains("mp4") || type.contains("m4a") || type.contains("aac")) return ".m4a";
            if (type.contains("flac")) return ".flac";
            if (type.contains("ogg") || type.contains("opus")) return ".ogg";
            if (type.contains("wav")) return ".wav";
        }
        return ".mp3";
    }

    static String stripExt(String n) {
        int dot = n.lastIndexOf('.');
        String s = dot > 0 ? n.substring(0, dot) : n;
        return s.replace('_', ' ').trim();
    }

    static String nz(String s, String d) { return s == null || s.trim().isEmpty() ? d : s.trim(); }

    static String readAll(InputStream in) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
        }
        return sb.toString();
    }
}
