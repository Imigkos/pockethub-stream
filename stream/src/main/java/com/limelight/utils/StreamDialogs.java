package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * One look for everything the stream screen pops up: dialogs, menus and short notices all use
 * the PocketHub theme's colours (from the activity's alert dialog theme), rounded cards and the
 * same accent focus ring as the rest of the app.
 */
public final class StreamDialogs {
    private StreamDialogs() {}

    public static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    /** A colour from a dialog's own (already PocketHub-themed) context. */
    public static int color(Context context, int attr, int fallback) {
        TypedValue value = new TypedValue();
        return context.getTheme().resolveAttribute(attr, value, true) ? value.data : fallback;
    }

    /** A colour from an activity's alert dialog theme, which is what carries PocketHub's palette. */
    public static int activityColor(Context context, int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.alertDialogTheme, value, true) && value.resourceId != 0) {
            return color(new android.view.ContextThemeWrapper(context, value.resourceId), attr, fallback);
        }
        return color(context, attr, fallback);
    }

    public static GradientDrawable rounded(Context context, int fill, int stroke, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, radiusDp));
        shape.setColor(fill);
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(context, 2), stroke);
        return shape;
    }

    /** Transparent at rest; a soft accent fill with an accent ring when focused, selected or pressed. */
    public static Drawable focusRing(Context context, int accent, int insetH, int insetV) {
        int glow = (accent & 0x00FFFFFF) | 0x33000000;
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, rounded(context, glow, accent, 12));
        states.addState(new int[]{android.R.attr.state_focused}, rounded(context, glow, accent, 12));
        states.addState(new int[]{android.R.attr.state_selected}, rounded(context, glow, accent, 12));
        states.addState(new int[]{}, rounded(context, Color.TRANSPARENT, Color.TRANSPARENT, 12));
        return new InsetDrawable(states, insetH, insetV, insetH, insetV);
    }

    /**
     * Gives a view the focus ring and then its padding. The order matters: setting a background
     * replaces the padding with the drawable's own, which is what let the ring cut into the text.
     */
    public static void ring(View view, int accent, int ringInsetH, int ringInsetV, int padH, int padV) {
        Context context = view.getContext();
        view.setBackground(focusRing(context, accent, ringInsetH, ringInsetV));
        view.setPadding(padH, padV, padH, padV);
    }

    /** Styles a dialog that is already showing: title, message, buttons, list and window. */
    public static AlertDialog style(AlertDialog dialog) {
        Context context = dialog.getContext();
        int accent = color(context, android.R.attr.colorAccent, Color.WHITE);
        int text = color(context, android.R.attr.textColorPrimary, Color.WHITE);
        int muted = color(context, android.R.attr.textColorSecondary, Color.LTGRAY);

        TextView title = (TextView) dialog.findViewById(context.getResources().getIdentifier("alertTitle", "id", "android"));
        if (title != null) {
            title.setTextColor(text);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        }
        TextView message = (TextView) dialog.findViewById(android.R.id.message);
        if (message != null) {
            message.setTextColor(muted);
            message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            message.setLineSpacing(0, 1.15f);
        }

        int[] which = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL};
        for (int id : which) {
            Button button = dialog.getButton(id);
            if (button == null || button.getVisibility() != View.VISIBLE) continue;
            button.setTextColor(id == AlertDialog.BUTTON_POSITIVE ? accent : text);
            button.setAllCaps(false);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            button.setStateListAnimator(null);
            button.setMinHeight(dp(context, 48));
            ring(button, accent, dp(context, 2), dp(context, 4), dp(context, 20), dp(context, 10));
        }

        ListView list = dialog.getListView();
        if (list != null) {
            list.setSelector(new ColorDrawable(Color.TRANSPARENT));
            list.setDivider(null);
            list.setDividerHeight(0);
            list.setClipToPadding(false);
            list.setPadding(0, 0, 0, dp(context, 14));
            list.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override
                public void onChildViewAdded(View parent, View child) {
                    if (child instanceof TextView) row((TextView) child, accent, text);
                }

                @Override
                public void onChildViewRemoved(View parent, View child) {}
            });
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                if (child instanceof TextView) row((TextView) child, accent, text);
            }
        }

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(Math.min(dp(context, 520), context.getResources().getDisplayMetrics().widthPixels), WindowManager.LayoutParams.WRAP_CONTENT);
            window.setDimAmount(0.6f);
        }
        return dialog;
    }

    /** Shows the dialog and styles it. */
    public static AlertDialog show(AlertDialog dialog) {
        dialog.show();
        return style(dialog);
    }

    public static AlertDialog show(AlertDialog.Builder builder) {
        return show(builder.create());
    }

    /** A large, D-pad friendly menu row. */
    public static void row(TextView row, int accent, int text) {
        Context context = row.getContext();
        row.setTextColor(text);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        row.setMinHeight(dp(context, 56));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setIncludeFontPadding(true);
        // The ring is inset 12 dp from the row's edges; 32 dp of padding keeps the text well clear of it.
        ring(row, accent, dp(context, 12), dp(context, 4), dp(context, 32), dp(context, 6));
    }

    private static final int NOTICE_TAG = 0x50484e54; // "PHNT"

    /**
     * A short notice at the bottom of the stream in the theme's colours. Falls back to a system
     * toast when there is no activity window to draw it in (for example from a service).
     */
    public static void notice(Context context, CharSequence message, boolean longer) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> notice(context, message, longer));
            return;
        }
        Activity activity = activity(context);
        ViewGroup root = activity == null || activity.isFinishing() ? null : (ViewGroup) activity.findViewById(android.R.id.content);
        if (root == null) {
            // No stream window to draw in (the stream is closing, or this came from a service): a system toast.
            // Calling notice() again here would recurse forever, since the context still has no window.
            android.widget.Toast.makeText(context.getApplicationContext(), message,
                    longer ? android.widget.Toast.LENGTH_LONG : android.widget.Toast.LENGTH_SHORT).show();
            return;
        }

        View previous = root.findViewWithTag(NOTICE_TAG);
        if (previous != null) root.removeView(previous);

        int accent = activityColor(activity, android.R.attr.colorAccent, Color.WHITE);
        int text = activityColor(activity, android.R.attr.textColorPrimary, Color.WHITE);
        int surface = activityColor(activity, android.R.attr.colorBackground, 0xFF18252E);

        TextView pill = new TextView(activity);
        pill.setTag(NOTICE_TAG);
        pill.setText(message);
        pill.setTextColor(text);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        pill.setGravity(Gravity.CENTER);
        pill.setMaxWidth(dp(activity, 560));
        pill.setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 12));
        pill.setBackground(rounded(activity, (surface & 0x00FFFFFF) | 0xF0000000, (accent & 0x00FFFFFF) | 0x99000000, 18));
        pill.setElevation(dp(activity, 6));
        pill.setFocusable(false);
        pill.setClickable(false);
        pill.setAlpha(0f);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = dp(activity, 32);
        root.addView(pill, params);
        pill.animate().alpha(1f).setDuration(150).start();
        pill.postDelayed(() -> pill.animate().alpha(0f).setDuration(250)
                .withEndAction(() -> root.removeView(pill)).start(), longer ? 3500 : 2000);
    }

    public static void notice(Context context, int message, boolean longer) {
        notice(context, context.getText(message), longer);
    }

    private static Activity activity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
