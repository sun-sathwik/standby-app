package com.sath.standby;

final class Battery {
    static boolean known;
    static int level = -1;
    static boolean charging, full;
    static long chargeMs = -1;

    private Battery() {}
}
