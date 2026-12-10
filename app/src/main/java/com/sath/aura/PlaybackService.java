package com.sath.aura;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;

/** Keeps music playing with the screen off and puts the controls on the lock screen and in notifications. */
public class PlaybackService extends Service {
    static PlaybackService I;
    private static final int ID = 7;
    private MediaSession session;
    private NotificationManager nm;
    private boolean foreground;
    private String artFor;
    private Bitmap art;

    static void ensure(Context c) {
        if (I != null) { I.update(); return; }
        try { c.startForegroundService(new Intent(c, PlaybackService.class)); } catch (Exception ignored) { }
    }

    @Override public void onCreate() {
        super.onCreate();
        I = this;
        nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel("play", "Now playing", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        session = new MediaSession(this, "Aura");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { Player.get(PlaybackService.this).start(); }
            @Override public void onPause() { Player.get(PlaybackService.this).pause(); }
            @Override public void onSkipToNext() { Player.get(PlaybackService.this).next(false); }
            @Override public void onSkipToPrevious() { Player.get(PlaybackService.this).prev(); }
            @Override public void onSeekTo(long pos) { Player.get(PlaybackService.this).seek(pos); }
            @Override public void onStop() { Player.get(PlaybackService.this).stop(); }
            @Override public void onCustomAction(String action, android.os.Bundle extras) {
                Player p = Player.get(PlaybackService.this);
                Song s = p.cur();
                if ("like".equals(action) && s != null) { Library.get(PlaybackService.this).like(s, !s.liked); p.fire(); }
            }
        });
        session.setSessionActivity(PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).putExtra("nowPlaying", true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        session.setActive(true);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Player p = Player.get(this);
        Library lib = Library.get(this);
        if (p.cur() == null) p.restore();
        String a = intent == null ? null : intent.getAction();
        if ("prev".equals(a)) p.prev();
        else if ("toggle".equals(a)) { if (p.cur() == null) shuffle(lib.songs, "Your Library"); else p.toggle(); }
        else if ("shuffleLiked".equals(a)) {
            java.util.List<Song> liked = lib.liked();
            if (liked.isEmpty()) shuffle(lib.songs, "Your Library"); else shuffle(liked, "Liked Songs");
        }
        else if ("shuffleAll".equals(a)) shuffle(lib.songs, "Your Library");
        else if ("next".equals(a)) p.next(false);
        else if ("like".equals(a)) { Song s = p.cur(); if (s != null) { Library.get(this).like(s, !s.liked); p.fire(); } }
        else if ("close".equals(a)) { p.stop(); stopForeground(STOP_FOREGROUND_REMOVE); foreground = false; stopSelf(); return START_NOT_STICKY; }
        // A started foreground service must show its notification right away.
        Notification n = build(p);
        if (n != null) { goForeground(n); update(); return START_NOT_STICKY; }
        // Nothing to play (empty library): satisfy Android's foreground rule, then open Aura so they can add music.
        goForeground(new Notification.Builder(this, "play").setSmallIcon(R.drawable.n_small).setContentTitle("Aura").build());
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        try {
            startActivity(new Intent(this, MainActivity.class).putExtra("tab", 3).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
        stopSelf();
        return START_NOT_STICKY;
    }

    private void shuffle(java.util.List<Song> songs, String from) {
        if (songs == null || songs.isEmpty()) return;
        Player.get(this).playList(new java.util.ArrayList<>(songs), -1, from, true);
    }

    private void goForeground(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(ID, n);
            foreground = true;
        } catch (Exception e) {
            nm.notify(ID, n);
        }
    }

    void update() {
        Player p = Player.get(this);
        Song s = p.cur();
        if (s == null) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foreground = false;
            stopSelf();
            return;
        }
        boolean playing = p.isPlaying() || (p.wantPlay && !p.prepared);
        if (!s.id.equals(artFor)) {
            artFor = s.id;
            art = null;
            final String want = s.id;
            Art.load(s, 400, b -> { if (want.equals(artFor)) { art = b; update(); } });
        }
        MediaMetadata.Builder mb = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, s.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, p.duration());
        if (art != null) mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(mb.build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP)
                .addCustomAction(new PlaybackState.CustomAction.Builder("like", s.liked ? "Unlike" : "Like",
                        s.liked ? R.drawable.n_heart_f : R.drawable.n_heart).build())
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, p.position(),
                        playing ? p.speed : 0f)
                .build());
        Notification n = build(p);
        if (n == null) return;
        if (playing) {
            goForeground(n);
        } else {
            if (foreground) { stopForeground(STOP_FOREGROUND_DETACH); foreground = false; }
            nm.notify(ID, n);
        }
    }

    private Notification build(Player p) {
        Song s = p.cur();
        if (s == null) return null;
        boolean playing = p.isPlaying() || (p.wantPlay && !p.prepared);
        Notification.Builder b = new Notification.Builder(this, "play")
                .setSmallIcon(R.drawable.n_small)
                .setContentTitle(s.title)
                .setContentText(s.artist)
                .setSubText(p.from)
                .setLargeIcon(art)
                .setOngoing(playing)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(session.getController().getSessionActivity())
                .setDeleteIntent(svc("close", 9))
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.n_prev), "Previous", svc("prev", 1)).build())
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this, playing ? R.drawable.n_pause : R.drawable.n_play),
                        playing ? "Pause" : "Play", svc("toggle", 2)).build())
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.n_next), "Next", svc("next", 3)).build())
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this, s.liked ? R.drawable.n_heart_f : R.drawable.n_heart),
                        "Like", svc("like", 4)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }

    private PendingIntent svc(String action, int code) {
        return PendingIntent.getService(this, code, new Intent(this, PlaybackService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if (!Player.get(this).isPlaying()) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); }
    }

    @Override public void onDestroy() {
        session.release();
        I = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
