package com.limelight;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ListView;
import android.widget.TextView;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import com.limelight.binding.input.GameInputDevice;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.utils.KeyConfigHelper;
import com.limelight.utils.KeyMapper;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Provide options for ongoing Game Stream.
 * <p>
 * Shown on back action in game activity.
 */
public class GameMenu implements Game.GameMenuCallbacks {

    public static final long KEY_UP_DELAY = 25;
    private static final long TEST_GAME_FOCUS_DELAY = 10;

    public static final String PREF_NAME = "specialPrefs"; // SharedPreferences的名称

    public static final String KEY_NAME = "special_key"; // 要保存的键名称

    public static class MenuOption {
        private final String label;
        private final boolean withGameFocus;
        private final Runnable runnable;

        public MenuOption(String label, boolean withGameFocus, Runnable runnable) {
            this.label = label;
            this.withGameFocus = withGameFocus;
            this.runnable = runnable;
        }

        public MenuOption(String label, Runnable runnable) {
            this(label, false, runnable);
        }
    }

    private final Game game;
    private final Context dialogScreenContext;

    private AlertDialog currentDialog;

    public GameMenu(Game game, Context dialogScreenContext) {
        this.game = game;
        this.dialogScreenContext = dialogScreenContext;
    }

    public GameMenu(Game game) {
        this.game = game;
        this.dialogScreenContext = game;
    }

    private String getString(int id) {
        return game.getResources().getString(id);
    }


    private void sendKeys(short[] keys) {
        game.sendKeys(keys);
    }

    private void runWithGameFocus(Runnable runnable) {
        // Ensure that the Game activity is still active (not finished)
        if (game.isFinishing()) {
            return;
        }
        // Check if the game window has focus again, if not try again after delay
        if (!game.hasWindowFocus() && dialogScreenContext instanceof Game) {
            new Handler().postDelayed(() -> runWithGameFocus(runnable), TEST_GAME_FOCUS_DELAY);
            return;
        }
        // Game Activity has focus, run runnable
        runnable.run();
    }

    private void run(MenuOption option) {
        if (option.runnable == null) {
            return;
        }

        if (option.withGameFocus) {
            runWithGameFocus(option.runnable);
        } else {
            option.runnable.run();
        }
    }

    // PocketHub Stream: the menu is drawn in the PocketHub theme the stream screen was started with
    // (its alert dialog style), with large rows and an accent focus ring for D-pad navigation.
    private Context menuContext() {
        return new ContextThemeWrapper(dialogScreenContext, game.getTheme());
    }

    private static int themeColor(Context context, int attr, int fallback) {
        TypedValue value = new TypedValue();
        return context.getTheme().resolveAttribute(attr, value, true) ? value.data : fallback;
    }

    private static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    private static GradientDrawable rounded(Context context, int fill, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, 12));
        shape.setColor(fill);
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(context, 2), stroke);
        return shape;
    }

    private void showMenuDialog(String title, MenuOption[] options) {
        AlertDialog.Builder builder = new AlertDialog.Builder(menuContext());
        Context themed = builder.getContext();
        int accent = themeColor(themed, android.R.attr.colorAccent, Color.WHITE);
        int text = themeColor(themed, android.R.attr.textColorPrimary, Color.WHITE);

        TextView heading = new TextView(themed);
        heading.setText(title.toUpperCase(java.util.Locale.ROOT));
        heading.setTextColor(accent);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        heading.setLetterSpacing(0.12f);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(dp(themed, 24), dp(themed, 22), dp(themed, 24), dp(themed, 8));
        builder.setCustomTitle(heading);

        final ArrayAdapter<String> actions = new ArrayAdapter<String>(themed, android.R.layout.simple_list_item_1) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView row = convertView instanceof TextView ? (TextView) convertView : new TextView(themed);
                row.setText(getItem(position));
                row.setTextColor(text);
                row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                row.setMinHeight(dp(themed, 56));
                row.setGravity(Gravity.CENTER_VERTICAL);
                // The ring is inset 12 dp from the row's edges; 32 dp of padding keeps the text well clear of it.
                row.setPadding(dp(themed, 32), dp(themed, 6), dp(themed, 32), dp(themed, 6));
                row.setIncludeFontPadding(true);
                StateListDrawable states = new StateListDrawable();
                int glow = (accent & 0x00FFFFFF) | 0x33000000;
                states.addState(new int[]{android.R.attr.state_pressed}, rounded(themed, glow, accent));
                states.addState(new int[]{android.R.attr.state_focused}, rounded(themed, glow, accent));
                states.addState(new int[]{android.R.attr.state_selected}, rounded(themed, glow, accent));
                states.addState(new int[]{}, rounded(themed, Color.TRANSPARENT, Color.TRANSPARENT));
                row.setBackground(new InsetDrawable(states, dp(themed, 12), dp(themed, 4), dp(themed, 12), dp(themed, 4)));
                return row;
            }
        };

        builder.setAdapter(actions, (dialog, which) -> {
            String label = actions.getItem(which);
            for (MenuOption option : options) {
                if (label != null && label.equals(option.label)) {
                    run(option);
                    break;
                }
            }
        });

        builder.setOnCancelListener(dialog -> hideMenu());

        if (currentDialog != null) {
            currentDialog.dismiss();
        }
        currentDialog = builder.show();
        ListView list = currentDialog.getListView();
        if (list != null) {
            list.setSelector(new ColorDrawable(Color.TRANSPARENT));
            list.setDrawSelectorOnTop(false);
            list.setDivider(null);
            list.setDividerHeight(0);
            list.setPadding(0, 0, 0, dp(themed, 14));
            list.setClipToPadding(false);
        }

        Window window = currentDialog.getWindow();

        if (window != null) {
            window.setLayout(Math.min(dp(themed, 480), themed.getResources().getDisplayMetrics().widthPixels), WindowManager.LayoutParams.WRAP_CONTENT);
            window.setDimAmount(0.6f);
            View decorView = window.getDecorView();
            decorView.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {

                    decorView.getViewTreeObserver().removeOnGlobalLayoutListener(this);

                    new Handler(Looper.getMainLooper()).post(() -> {
                        for (MenuOption option : options) {
                            actions.add(option.label);
                        }
                        actions.notifyDataSetChanged();
                    });
                }
            });
        }
    }

    private void showSpecialKeysMenu() {
        List<MenuOption> options = new ArrayList<>();

        // PocketHub Stream: the keys a controller can't press, for a PC on the TV or desk.
        options.add(new MenuOption("Esc", () -> sendKeys(new short[]{KeyboardTranslator.VK_ESCAPE})));
        options.add(new MenuOption("Alt + Tab", () -> sendKeys(new short[]{KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_TAB})));
        options.add(new MenuOption("Alt + Enter (fullscreen)", () -> sendKeys(new short[]{KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_RETURN})));
        options.add(new MenuOption("Alt + F4 (close window)", () -> sendKeys(new short[]{KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_F4})));
        options.add(new MenuOption("F11", () -> sendKeys(new short[]{KeyboardTranslator.VK_F11})));
        options.add(new MenuOption("Shift + Tab (Steam overlay)", () -> sendKeys(new short[]{KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_TAB})));
        options.add(new MenuOption("Win + G (Game Bar)", () -> sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_G})));
        options.add(new MenuOption("Win", () -> sendKeys(new short[]{KeyboardTranslator.VK_LWIN})));
        options.add(new MenuOption("Task Manager", () -> sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_ESCAPE})));

        // Import custom shortcuts
        SharedPreferences preferences = game.getSharedPreferences(PREF_NAME, Activity.MODE_PRIVATE);
        String value = preferences.getString(KEY_NAME,"");

        if(!TextUtils.isEmpty(value)){
            try {
                KeyConfigHelper.ShortcutFile shortcutFile = KeyConfigHelper.parseShortcutFile(value);
                if (shortcutFile != null && shortcutFile.data != null && !shortcutFile.data.isEmpty()) {
                    List<KeyConfigHelper.Shortcut> data = shortcutFile.data;
                    for (KeyConfigHelper.Shortcut sc : data) {
                        List<String> keys = sc.keys;
                        short[] keyCodes = new short[keys.size()];

                        for (int i = 0; i < keys.size(); i++) {
                            String code = keys.get(i);
                            int keycode;

                            if (code.startsWith("0x")) {               // literal hex value
                                keycode = Integer.parseInt(code.substring(2), 16);
                            } else if (code.startsWith("VK_")) {       // symbolic constant in KeyMapper
                                Field field = KeyMapper.class.getDeclaredField(code);
                                keycode = field.getInt(null);
                            } else {                                   // unsupported
                                throw new IllegalArgumentException("Unknown key code: " + code);
                            }
                            keyCodes[i] = (short) keycode;
                        }

                        // Whatever MenuOption looks like in your project
                        MenuOption option = new MenuOption(sc.name, () -> sendKeys(keyCodes));
                        options.add(option);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
                Toast.makeText(game,getString(R.string.wrong_import_format),Toast.LENGTH_SHORT).show();
            }
        }
        showMenuDialog("Send keys", options.toArray(new MenuOption[options.size()]));
    }

    private void showServerCmd(ArrayList<String> serverCmds) {
        List<MenuOption> options = new ArrayList<>();

        AtomicInteger index = new AtomicInteger(0);
        for (String str : serverCmds) {
            final int finalI = index.getAndIncrement();
            options.add(new MenuOption("> " + str, true, () -> game.sendExecServerCmd(finalI)));
        };

        showMenuDialog("PC commands", options.toArray(new MenuOption[options.size()]));
    }

    public void showMenu(GameInputDevice device) {
        // PocketHub Stream: a short menu for a handheld with a controller. Artemis's touch, zoom,
        // rotation, clipboard and on-screen controller options were removed.
        List<MenuOption> options = new ArrayList<>();

        options.add(new MenuOption("Quit game", game::quit));
        options.add(new MenuOption("Back to PocketHub (game keeps running)", game::disconnect));
        options.add(new MenuOption("Resume", null));
        // The full PC keyboard overlay (what a four-finger tap shows), not Android's text keyboard.
        options.add(new MenuOption("Keyboard", true, game::toggleFullKeyboard));
        options.add(new MenuOption("Send keys", () -> {
            hideMenu();
            showSpecialKeysMenu();
        }));
        if (game.allowChangeMouseMode) {
            options.add(new MenuOption("Mouse mode", true, () -> game.selectMouseMode(dialogScreenContext)));
        }
        options.add(new MenuOption("Stream stats on or off", true, game::toggleHUD));
        ArrayList<String> serverCmds = game.getServerCmds();
        if (serverCmds != null && !serverCmds.isEmpty()) {
            options.add(new MenuOption("PC commands", () -> {
                hideMenu();
                showServerCmd(serverCmds);
            }));
        }
        if (device != null) {
            options.addAll(device.getGameMenuOptions());
        }

        showMenuDialog("Stream", options.toArray(new MenuOption[options.size()]));
    }

    @Override
    public void hideMenu() {
        if (currentDialog != null && currentDialog.isShowing()) {
            currentDialog.dismiss();
        }
        currentDialog = null;
    }

    @Override
    public boolean isMenuOpen() {
        return currentDialog != null && currentDialog.isShowing();
    }
}
