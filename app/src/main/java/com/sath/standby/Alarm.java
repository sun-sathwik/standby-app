package com.sath.standby;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Plays the phone's alarm sound and vibrates until stopped. */
final class Alarm {
    private static Ringtone rt;
    private static Vibrator vib;

    private Alarm() {}

    static void start(Context c) {
        stop();
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            rt = RingtoneManager.getRingtone(c.getApplicationContext(), u);
            if (rt != null) {
                rt.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
                if (Build.VERSION.SDK_INT >= 28) rt.setLooping(true);
                rt.play();
            }
        } catch (Exception ignored) {
        }
        try {
            vib = (Vibrator) c.getApplicationContext().getSystemService(Context.VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator()) {
                vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 500, 500}, 0));
            }
        } catch (Exception ignored) {
        }
    }

    static void stop() {
        try {
            if (rt != null) rt.stop();
        } catch (Exception ignored) {
        }
        rt = null;
        try {
            if (vib != null) vib.cancel();
        } catch (Exception ignored) {
        }
    }
}
