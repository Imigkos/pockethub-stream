package com.limelight;

/**
 * PocketHub "Bad connection" mode: Apollo can't change the bitrate during a stream, so the handheld keeps its own cap
 * per network (home / remote) and moves it between streams, or reconnects lower when a stream keeps struggling.
 */
public final class AdaptiveBitrate {
    private AdaptiveBitrate() {}

    /** Never steps below this (kbps). */
    public static final int MIN_KBPS = 3000;
    /** Lost frames (percent) that count as a struggling session. */
    static final double STEP_DOWN_LOSS = 2.0;
    /** Lost frames (percent) under which a long enough session counts as clean. */
    static final double STEP_UP_LOSS = 0.3;

    /** The bitrate after a struggle: 30% lower, not under [MIN_KBPS]; [current] itself when it can't go lower. */
    public static int lower(int current) {
        return Math.max(MIN_KBPS, Math.min(current, (int) (current * 0.7)));
    }

    /**
     * The cap for the next stream after a session at [current] kbps (the chosen bitrate is [target]):
     * 30% lower after real loss, 25% higher after a clean session of 2 minutes or more,
     * 0 when the cap reaches the chosen bitrate again (no cap), or -1 to leave it as it is.
     */
    public static int afterSession(int current, int target, long durationSec, int framesTotal, int framesLost) {
        if (durationSec < 45 || framesTotal < 600 || current <= 0) return -1;
        double loss = framesLost * 100.0 / framesTotal;
        if (loss >= STEP_DOWN_LOSS) {
            int next = lower(current);
            return next < current ? next : -1;
        }
        if (loss < STEP_UP_LOSS && durationSec >= 120 && current < target) {
            int next = (int) (current * 1.25);
            return next >= target ? 0 : next;
        }
        return -1;
    }
}
