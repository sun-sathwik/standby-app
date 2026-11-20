package com.sath.standby;

/** Anything on screen that changes with time. */
interface Tick {
    void tick(long now, boolean secondChanged);
}
