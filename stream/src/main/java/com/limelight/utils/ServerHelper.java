package com.limelight.utils;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;

import com.limelight.LimeLog;
import com.limelight.preferences.PreferenceConfiguration;

public class ServerHelper {
    public static final String CONNECTION_TEST_SERVER = "android.conntest.moonlight-stream.org";

    public static Display getActiveDisplay(Context context, PreferenceConfiguration prefs) {
        Display secondary = getSecondaryDisplay(context);
        if (secondary != null && (prefs.enableFullExDisplay)) {
            return secondary;
        } else {
            return ((DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
        }
    }

    public static Display getSecondaryDisplay(Context context) {
        DisplayManager displayManager = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        for (Display displayVariant : displayManager.getDisplays()) {
            LimeLog.info(displayVariant.toString());
            if (displayVariant.getDisplayId() != Display.DEFAULT_DISPLAY) {
                return displayVariant;
            }
        }
        return null;
    }
}
