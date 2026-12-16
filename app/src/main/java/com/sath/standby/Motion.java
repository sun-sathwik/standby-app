package com.sath.standby;

import android.animation.ValueAnimator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/** Shared easing curves. All animators follow the phone's "Animator duration scale" setting. */
final class Motion {
    private Motion() {}

    /** Strong ease-out: starts fast, settles gently. For things entering, leaving and responding to touch. */
    static final Interpolator OUT = new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    /** Strong ease-in-out: for things moving from one place to another on screen. */
    static final Interpolator IN_OUT = new PathInterpolator(0.77f, 0f, 0.175f, 1f);

    /** False when the user has turned animations off. */
    static boolean enabled() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static int mix(int c1, int c2, float t) {
        int a = Math.round(lerp(c1 >>> 24, c2 >>> 24, t));
        int r = Math.round(lerp((c1 >> 16) & 0xFF, (c2 >> 16) & 0xFF, t));
        int g = Math.round(lerp((c1 >> 8) & 0xFF, (c2 >> 8) & 0xFF, t));
        int b = Math.round(lerp(c1 & 0xFF, c2 & 0xFF, t));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
