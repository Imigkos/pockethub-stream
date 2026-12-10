package com.limelight;

import android.content.Intent;

/**
 * PocketHub Stream: the stream to reopen when PocketHub returns after the screen went off mid-game.
 * Kept apart from Game so PocketHub can read it without loading the stream screen's class.
 */
public final class PocketHubResume {
    public static volatile Intent intent;
    public static volatile long at;

    private PocketHubResume() {}
}
