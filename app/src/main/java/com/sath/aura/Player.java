package com.sath.aura;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Plays the queue. One instance for the whole app; the service shows it on the lock screen. */
final class Player implements MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener,
        MediaPlayer.OnErrorListener, AudioManager.OnAudioFocusChangeListener {

    static Player I;

    static Player get(Context c) {
        if (I == null) I = new Player(c.getApplicationContext());
        return I;
    }

    final Context ctx;
    MediaPlayer mp;
    boolean prepared, wantPlay;
    long pendingSeek = -1;
    final ArrayList<Song> queue = new ArrayList<>();
    ArrayList<Song> base = new ArrayList<>();
    int idx = -1;
    int userAdded;
    boolean shuffle;
    int repeat; // 0 off, 1 all, 2 one
    float speed = 1f;
    String from = "";
    long sleepAt;
    boolean sleepEndOfTrack;
    Equalizer eq;
    int eqPreset = -1;
    int errors;
    final ArrayList<Runnable> listeners = new ArrayList<>();
    private final AudioManager am;
    private AudioFocusRequest afr;
    private boolean resumeOnFocus;
    private final SharedPreferences sp;

    private Player(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        sp = c.getSharedPreferences("player", Context.MODE_PRIVATE);
        shuffle = sp.getBoolean("shuffle", false);
        repeat = sp.getInt("repeat", 0);
        speed = sp.getFloat("speed", 1f);
        eqPreset = sp.getInt("eq", -1);
        BroadcastReceiver noisy = new BroadcastReceiver() {
            @Override public void onReceive(Context cx, Intent i) { if (isPlaying()) pause(); }
        };
        IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED);
        else c.registerReceiver(noisy, f);
        U.MAIN.postDelayed(sleepCheck, 1000);
    }

    Song cur() { return idx >= 0 && idx < queue.size() ? queue.get(idx) : null; }

    // ------------------------------------------------------------------ queue

    void playList(List<Song> list, int start, String from, Boolean shuf) {
        if (list == null || list.isEmpty()) return;
        base = new ArrayList<>(list);
        this.from = from == null ? "" : from;
        if (shuf != null) shuffle = shuf;
        int st = start >= 0 && start < list.size() ? start : (shuffle ? (int) (Math.random() * list.size()) : 0);
        queue.clear();
        if (shuffle) {
            Song first = list.get(st);
            ArrayList<Song> rest = new ArrayList<>(list);
            rest.remove(st);
            Collections.shuffle(rest);
            queue.add(first);
            queue.addAll(rest);
            idx = 0;
        } else {
            queue.addAll(list);
            idx = st;
        }
        userAdded = 0;
        errors = 0;
        persistPrefs();
        load(true, 0);
    }

    void setShuffle(boolean on) {
        shuffle = on;
        persistPrefs();
        Song c = cur();
        if (c == null) { fire(); return; }
        ArrayList<Song> ua = new ArrayList<>(queue.subList(idx + 1, Math.min(queue.size(), idx + 1 + userAdded)));
        queue.clear();
        if (on) {
            ArrayList<Song> rest = new ArrayList<>(base);
            rest.remove(c);
            Collections.shuffle(rest);
            queue.add(c);
            queue.addAll(ua);
            queue.addAll(rest);
            idx = 0;
        } else {
            queue.addAll(base);
            int bi = base.indexOf(c);
            if (bi < 0) { queue.add(0, c); bi = 0; }
            idx = bi;
            queue.addAll(idx + 1, ua);
        }
        fire();
    }

    void cycleRepeat() { repeat = (repeat + 1) % 3; persistPrefs(); fire(); }

    void playNext(Song s) {
        if (cur() == null) { playList(Collections.singletonList(s), 0, "Queue", false); return; }
        queue.add(idx + 1, s);
        userAdded++;
        fire();
    }

    void addToQueue(Song s) {
        if (cur() == null) { playList(Collections.singletonList(s), 0, "Queue", false); return; }
        queue.add(Math.min(queue.size(), idx + 1 + userAdded), s);
        userAdded++;
        fire();
    }

    void removeAt(int i) {
        if (i == idx || i < 0 || i >= queue.size()) return;
        queue.remove(i);
        if (i < idx) idx--;
        else if (i <= idx + userAdded) userAdded = Math.max(0, userAdded - 1);
        fire();
    }

    void clearUpNext() {
        while (queue.size() > idx + 1) queue.remove(queue.size() - 1);
        userAdded = 0;
        fire();
    }

    /** Takes a deleted song out of the queue, moving on if it was playing. */
    void forget(Song s) {
        boolean wasCur = s == cur();
        boolean wasPlaying = isPlaying();
        for (int i = queue.size() - 1; i >= 0; i--) if (queue.get(i) == s && i != idx) removeAt(i);
        base.remove(s);
        if (wasCur) {
            queue.remove(idx);
            if (queue.isEmpty()) {
                if (mp != null) mp.reset();
                prepared = false;
                idx = -1;
                persistQueue();
                fire();
                return;
            }
            if (idx >= queue.size()) idx = 0;
            if (userAdded > 0) userAdded--;
            load(wasPlaying, 0);
        }
    }

    void jump(int i) {
        if (i < 0 || i >= queue.size()) return;
        if (i > idx) userAdded = Math.max(0, userAdded - (i - idx));
        else userAdded = 0;
        idx = i;
        load(true, 0);
    }

    void next(boolean auto) {
        if (queue.isEmpty()) return;
        if (userAdded > 0) userAdded--;
        if (auto && sleepEndOfTrack) {
            sleepEndOfTrack = false;
            if (idx + 1 < queue.size()) idx++;
            load(false, 0);
            return;
        }
        if (idx + 1 < queue.size()) { idx++; load(true, 0); }
        else if (repeat == 1 || !auto) { idx = 0; load(true, 0); }
        else { idx = 0; load(false, 0); }
    }

    void prev() {
        if (position() > 3000 || idx <= 0) { seek(0); return; }
        idx--;
        load(true, 0);
    }

    // ------------------------------------------------------------------ playback

    private void ensureMp() {
        if (mp != null) return;
        mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        mp.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK);
        mp.setOnPreparedListener(this);
        mp.setOnCompletionListener(this);
        mp.setOnErrorListener(this);
        try {
            eq = new Equalizer(0, mp.getAudioSessionId());
            if (eqPreset >= 0 && eqPreset < eq.getNumberOfPresets()) { eq.usePreset((short) eqPreset); eq.setEnabled(true); }
        } catch (Throwable t) { eq = null; }
    }

    void load(boolean play, long seekTo) {
        Song s = cur();
        if (s == null) return;
        ensureMp();
        prepared = false;
        wantPlay = play;
        pendingSeek = seekTo > 0 ? seekTo : -1;
        try {
            mp.reset();
            if (s.isUri()) mp.setDataSource(ctx, Uri.parse(s.src)); else mp.setDataSource(s.src);
            mp.prepareAsync();
        } catch (Exception e) {
            onError(mp, 0, 0);
            return;
        }
        if (play) {
            s.lastPlayed = System.currentTimeMillis();
            s.plays++;
            Library.get(ctx).save();
        }
        persistQueue();
        fire();
    }

    @Override public void onPrepared(MediaPlayer m) {
        prepared = true;
        errors = 0;
        if (pendingSeek > 0) { m.seekTo((int) pendingSeek); pendingSeek = -1; }
        if (wantPlay) start(); else fire();
    }

    @Override public void onCompletion(MediaPlayer m) {
        if (repeat == 2 && !sleepEndOfTrack) { m.seekTo(0); m.start(); fire(); return; }
        next(true);
    }

    @Override public boolean onError(MediaPlayer m, int what, int extra) {
        prepared = false;
        errors++;
        Song s = cur();
        Toast.makeText(ctx, "Can't play " + (s == null ? "this song" : "“" + s.title + "”") + ". Skipping.", Toast.LENGTH_SHORT).show();
        if (errors < Math.min(queue.size(), 8) && queue.size() > 1) U.MAIN.postDelayed(() -> next(false), 400);
        fire();
        return true;
    }

    void start() {
        if (!prepared) { wantPlay = true; fire(); return; }
        if (!focus()) return;
        mp.setVolume(1f, 1f);
        mp.start();
        applySpeed();
        PlaybackService.ensure(ctx);
        fire();
    }

    void pause() {
        wantPlay = false;
        if (prepared && mp.isPlaying()) mp.pause();
        persistQueue();
        fire();
    }

    void toggle() {
        if (cur() == null) return;
        if (isPlaying() || (!prepared && wantPlay)) pause(); else start();
    }

    void stop() {
        pause();
        if (afr != null) am.abandonAudioFocusRequest(afr);
    }

    void seek(long ms) {
        if (prepared) mp.seekTo((int) Math.max(0, ms)); else pendingSeek = ms;
        fire();
    }

    long position() {
        try { return prepared ? mp.getCurrentPosition() : Math.max(0, pendingSeek); } catch (Exception e) { return 0; }
    }

    long duration() {
        try { if (prepared && mp.getDuration() > 0) return mp.getDuration(); } catch (Exception ignored) { }
        Song s = cur();
        return s == null ? 0 : s.duration;
    }

    boolean isPlaying() {
        try { return prepared && mp.isPlaying(); } catch (Exception e) { return false; }
    }

    void setSpeed(float f) {
        speed = f;
        persistPrefs();
        applySpeed();
        fire();
    }

    private void applySpeed() {
        if (!isPlaying()) return;
        try { mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speed)); } catch (Exception ignored) { }
    }

    void setEq(int preset) {
        eqPreset = preset;
        persistPrefs();
        ensureMp();
        if (eq == null) return;
        try {
            if (preset < 0) eq.setEnabled(false);
            else { eq.usePreset((short) preset); eq.setEnabled(true); }
        } catch (Throwable ignored) { }
        fire();
    }

    List<String> eqPresets() {
        ensureMp();
        ArrayList<String> out = new ArrayList<>();
        if (eq == null) return out;
        try { for (short i = 0; i < eq.getNumberOfPresets(); i++) out.add(eq.getPresetName(i)); } catch (Throwable ignored) { }
        return out;
    }

    // ------------------------------------------------------------------ sleep timer

    void sleepIn(int minutes) {
        sleepEndOfTrack = false;
        sleepAt = minutes <= 0 ? 0 : System.currentTimeMillis() + minutes * 60000L;
        fire();
    }

    void sleepAtEnd() { sleepAt = 0; sleepEndOfTrack = true; fire(); }

    private final Runnable sleepCheck = new Runnable() {
        @Override public void run() {
            if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                sleepAt = 0;
                if (isPlaying()) {
                    // fade out over three seconds
                    final float[] v = {1f};
                    U.MAIN.post(new Runnable() {
                        @Override public void run() {
                            v[0] -= 0.1f;
                            if (v[0] <= 0 || !isPlaying()) { pause(); if (mp != null) mp.setVolume(1f, 1f); return; }
                            mp.setVolume(v[0], v[0]);
                            U.MAIN.postDelayed(this, 300);
                        }
                    });
                } else fire();
            }
            U.MAIN.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------------ audio focus

    private boolean focus() {
        if (afr == null) {
            afr = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(this).build();
        }
        return am.requestAudioFocus(afr) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    @Override public void onAudioFocusChange(int change) {
        switch (change) {
            case AudioManager.AUDIOFOCUS_LOSS:
                resumeOnFocus = false;
                pause();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                if (isPlaying()) { resumeOnFocus = true; pause(); }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (mp != null) mp.setVolume(0.25f, 0.25f);
                break;
            case AudioManager.AUDIOFOCUS_GAIN:
                if (mp != null) mp.setVolume(1f, 1f);
                if (resumeOnFocus) { resumeOnFocus = false; start(); }
                break;
        }
    }

    // ------------------------------------------------------------------ saving where you were

    private void persistPrefs() {
        sp.edit().putBoolean("shuffle", shuffle).putInt("repeat", repeat).putFloat("speed", speed).putInt("eq", eqPreset).apply();
    }

    void persistQueue() {
        StringBuilder ids = new StringBuilder();
        for (Song s : queue) { if (ids.length() > 0) ids.append(','); ids.append(s.id); }
        StringBuilder bids = new StringBuilder();
        for (Song s : base) { if (bids.length() > 0) bids.append(','); bids.append(s.id); }
        sp.edit().putString("queue", ids.toString()).putString("base", bids.toString()).putInt("idx", idx)
                .putLong("pos", position()).putString("from", from).apply();
    }

    /** Brings back the last song and queue when the app opens, paused where you left off. */
    void restore() {
        if (cur() != null) return;
        Library lib = Library.get(ctx);
        String ids = sp.getString("queue", "");
        if (ids.isEmpty()) return;
        queue.clear();
        for (String id : ids.split(",")) { Song s = lib.byId.get(id); if (s != null) queue.add(s); }
        base = new ArrayList<>();
        for (String id : sp.getString("base", "").split(",")) { Song s = lib.byId.get(id); if (s != null) base.add(s); }
        if (base.isEmpty()) base.addAll(queue);
        idx = Math.min(sp.getInt("idx", 0), queue.size() - 1);
        from = sp.getString("from", "");
        if (idx >= 0) load(false, sp.getLong("pos", 0));
    }

    void fire() {
        for (Runnable r : new ArrayList<>(listeners)) r.run();
        if (PlaybackService.I != null) PlaybackService.I.update();
        AuraWidget.push(ctx, false);
    }
}
