package io.rns.evalauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Category Grid View Launcher Settings with Sub-Menu Grids and Focus Scale Animations. */
public final class LauncherSettingsActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    static final String EXTRA_REORDER = "io.rns.evalauncher.extra.REORDER_FROM_SETTINGS";
    private SharedPreferences choices;
    private static final int[] DOCK_OPACITIES = {30, 50, 70, 100};
    private static final int[] WALLPAPER_ROTATIONS = {-1, 0, 5, 15, 30, 60, 1440};
    private static final String[] CLOCK_FORMATS = {"system", "12", "24"};
    private static final String[] THEME_MODES = {Config.THEME_MODE_SYSTEM, Config.THEME_MODE_LIGHT, Config.THEME_MODE_DARK};
    private int columns;
    private int rowsBelowDock;
    private int dockOpacity;
    private int wallpaperRotationMinutes;
    private String clockFormat;
    private String themeMode;
    private boolean animations;
    private boolean advancedEffects;
    private Config config;

    static final class CategoryItem {
        final int id;
        final String title;
        final int iconRes;

        CategoryItem(int id, String title, int iconRes) {
            this.id = id;
            this.title = title;
            this.iconRes = iconRes;
        }
    }

    private static final int CAT_HOMESCREEN = 1;
    private static final int CAT_CLOCK = 2;
    private static final int CAT_WALLPAPER = 3;
    private static final int CAT_UPDATES = 4;
    private static final int CAT_SYSTEM = 5;
    private static final int CAT_ABOUT = 6;
    private static final int CAT_REORDER = 7;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);

        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        config = Config.load(this);

        columns = config.columns;
        rowsBelowDock = config.rowsBelowDock;
        dockOpacity = config.dockOpacity;
        wallpaperRotationMinutes = choices.getInt(Config.WALLPAPER_ROTATION_KEY, -1);
        clockFormat = config.clockFormat;
        themeMode = config.themeMode;
        animations = config.animations;
        advancedEffects = config.animations && config.advancedEffects;

        List<CategoryItem> categories = new ArrayList<>();
        categories.add(new CategoryItem(CAT_HOMESCREEN, "Homescreen Layout", R.drawable.ic_apps));
        categories.add(new CategoryItem(CAT_CLOCK, "Clock & Motion", R.drawable.ic_home_settings));
        categories.add(new CategoryItem(CAT_WALLPAPER, "Wallpaper & Themes", R.drawable.ic_picture));
        categories.add(new CategoryItem(CAT_UPDATES, "Updates & Startup", R.drawable.ic_settings));
        categories.add(new CategoryItem(CAT_SYSTEM, "System Settings", R.drawable.ic_wifi));
        categories.add(new CategoryItem(CAT_ABOUT, "About & Credits", R.drawable.ic_home_settings_pill));
        if (config.launcherSettingsButton) {
            categories.add(new CategoryItem(CAT_REORDER, getString(R.string.reorder), R.drawable.ic_swap_vert));
        }

        RecyclerView grid = findViewById(R.id.categoryGrid);
        grid.setLayoutManager(new GridLayoutManager(this, 3));
        grid.setAdapter(new CategoryAdapter(this, categories, this::openCategorySection));

        boolean isLight = Config.isLightMode(this, themeMode);
        TextView chaiBtn = findViewById(R.id.chaiButton);
        if (isLight) {
            findViewById(R.id.settingsRoot).setBackgroundColor(0xFFF8FAFC);
            TextView title = findViewById(R.id.settingsTitle);
            if (title != null) title.setTextColor(0xFF0F172A);
            TextView subtitle = findViewById(R.id.settingsSubtitle);
            if (subtitle != null) subtitle.setTextColor(0xFF64748B);
            TextView footer = findViewById(R.id.settingsFooter);
            if (footer != null) footer.setTextColor(0xFF64748B);
            if (chaiBtn != null) {
                chaiBtn.setBackgroundResource(R.drawable.settings_choice_bg_light);
                chaiBtn.setTextColor(0xFF0F172A);
                chaiBtn.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(0xFF059669));
            }
        }

        if (chaiBtn != null) {
            final float density = getResources().getDisplayMetrics().density;
            chaiBtn.setOnFocusChangeListener((v, focused) -> {
                v.animate()
                        .scaleX(focused ? 1.05f : 1.00f)
                        .scaleY(focused ? 1.05f : 1.00f)
                        .translationZ(focused ? 8f * density : 0f)
                        .setDuration(focused ? 180 : 140)
                        .setInterpolator(focused ? new DecelerateInterpolator(1.5f) : new AccelerateInterpolator())
                        .start();
            });
            chaiBtn.setOnClickListener(v -> showChaiDialog());
        }
    }

    /** The UPI QR for "Buy me a chai". The code is drawn without smoothing so its modules stay sharp. */
    private void showChaiDialog() {
        View view = getLayoutInflater().inflate(R.layout.dialog_chai, null);
        TextView doneButton = view.findViewById(R.id.chaiDoneButton);
        boolean isLight = Config.isLightMode(this, themeMode);
        if (isLight) {
            view.setBackgroundResource(R.drawable.dialog_rounded_bg_light);
            TextView title = view.findViewById(R.id.chaiTitle);
            if (title != null) title.setTextColor(0xFF059669);
            TextView subtitle = view.findViewById(R.id.chaiSubtitle);
            if (subtitle != null) subtitle.setTextColor(0xFF64748B);
            TextView upiId = view.findViewById(R.id.chaiUpiId);
            if (upiId != null) upiId.setTextColor(0xFF0F172A);
            TextView thanks = view.findViewById(R.id.chaiThanks);
            if (thanks != null) thanks.setTextColor(0xFF64748B);
            if (doneButton != null) {
                doneButton.setBackgroundResource(R.drawable.settings_choice_bg_light);
                doneButton.setTextColor(0xFF0F172A);
            }
        }
        ImageView qr = view.findViewById(R.id.chaiQr);
        Bitmap bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.upi_qr);
        if (bitmap != null) {
            BitmapDrawable drawable = new BitmapDrawable(getResources(), bitmap);
            drawable.setFilterBitmap(false);
            qr.setImageDrawable(drawable);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        if (doneButton != null) {
            final float density = getResources().getDisplayMetrics().density;
            doneButton.setOnFocusChangeListener((v, focused) -> {
                v.animate()
                        .scaleX(focused ? 1.05f : 1.00f)
                        .scaleY(focused ? 1.05f : 1.00f)
                        .translationZ(focused ? 8f * density : 0f)
                        .setDuration(focused ? 180 : 140)
                        .setInterpolator(focused ? new DecelerateInterpolator(1.5f) : new AccelerateInterpolator())
                        .start();
            });
            doneButton.setOnClickListener(v -> dialog.dismiss());
        }

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            float density = getResources().getDisplayMetrics().density;
            dialog.getWindow().setLayout((int) (440 * density), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (doneButton != null) {
            doneButton.requestFocus();
        }
    }

    static final class SubGridItem {
        final int id;
        final String title;
        String value;
        final String hint;

        SubGridItem(int id, String title, String value, String hint) {
            this.id = id;
            this.title = title;
            this.value = value;
            this.hint = hint;
        }
    }

    private static final int ITEM_COLUMNS = 101;
    private static final int ITEM_ROWS = 102;
    private static final int ITEM_DOCK = 103;
    private static final int ITEM_THEME_MODE = 104;

    private static final int ITEM_CLOCK_FORMAT = 201;
    private static final int ITEM_ANIMATIONS = 202;
    private static final int ITEM_ADVANCED = 203;

    private static final int ITEM_DEFAULT_THEME = 301;
    private static final int ITEM_ADD_THEME = 302;
    private static final int ITEM_PICK_WALLPAPER = 303;
    private static final int ITEM_FETCH_REDDIT = 304;
    private static final int ITEM_WALLPAPER_ROTATION = 305;

    private static final int ITEM_CHECK_UPDATE = 401;
    private static final int ITEM_OPEN_START = 402;

    private static final int ITEM_DEFAULT_HOME = 501;
    private static final int ITEM_TV_SETTINGS = 502;

    private static final int ITEM_DEV_INFO = 601;
    private static final int ITEM_TELEGRAM = 602;
    private static final int ITEM_GITHUB = 603;
    private static final int ITEM_CREDITS = 604;

    private void openCategorySection(CategoryItem category) {
        if (category.id == CAT_REORDER) {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_REORDER, true));
            finish();
            return;
        }

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_settings_grid, null);
        TextView title = dialogView.findViewById(R.id.dialogTitle);
        TextView subtitle = dialogView.findViewById(R.id.dialogSubtitle);
        RecyclerView gridView = dialogView.findViewById(R.id.subGridRecyclerView);

        title.setText(category.title);
        List<SubGridItem> items = new ArrayList<>();

        switch (category.id) {
            case CAT_HOMESCREEN:
                subtitle.setText("Press OK on a card to adjust setting value");
                items.add(new SubGridItem(ITEM_COLUMNS, getString(R.string.columns_label), "‹ " + columns + " ›", "Press OK to cycle (4..7)"));
                items.add(new SubGridItem(ITEM_ROWS, getString(R.string.rows_below_dock_label), "‹ " + rowsBelowDock + " ›", "Press OK to cycle (0..3)"));
                items.add(new SubGridItem(ITEM_DOCK, getString(R.string.dock_opacity_label), "‹ " + dockOpacity + "% ›", "Press OK to cycle opacity"));
                items.add(new SubGridItem(ITEM_THEME_MODE, getString(R.string.theme_mode_label), "‹ " + themeModeLabel(themeMode) + " ›", "Press OK to cycle Dark/Light/System"));
                break;

            case CAT_CLOCK:
                subtitle.setText("Customize clock format and motion animations");
                items.add(new SubGridItem(ITEM_CLOCK_FORMAT, getString(R.string.dream_name), "‹ " + clockFormatLabel(clockFormat) + " ›", "Press OK to cycle format"));
                items.add(new SubGridItem(ITEM_ANIMATIONS, "Animations", animations ? getString(R.string.on) : getString(R.string.off), "Press OK to toggle"));
                items.add(new SubGridItem(ITEM_ADVANCED, getString(R.string.advanced_effects), advancedEffects ? getString(R.string.on) : getString(R.string.off), "Press OK to toggle"));
                break;

            case CAT_WALLPAPER:
                subtitle.setText("Themes and Wallpaper visual selection");
                items.add(new SubGridItem(ITEM_DEFAULT_THEME, "Default Theme", "Reset Choices", "Revert to built-in theme"));
                items.add(new SubGridItem(ITEM_ADD_THEME, "Online Theme Store", "Browse Themes", "Download & apply 1-click themes"));
                items.add(new SubGridItem(ITEM_PICK_WALLPAPER, "Choose Wallpaper", "Visual Grid Previews", "Select 16:9 wallpaper card"));
                items.add(new SubGridItem(ITEM_FETCH_REDDIT, getString(R.string.wallpaper_fetch_title), getString(R.string.wallpaper_fetch_value), getString(R.string.wallpaper_fetch_hint)));
                items.add(new SubGridItem(ITEM_WALLPAPER_ROTATION, getString(R.string.wallpaper_rotation_label),
                        "‹ " + rotationLabel(wallpaperRotationMinutes) + " ›", getString(R.string.wallpaper_rotation_hint)));
                break;

            case CAT_UPDATES:
                subtitle.setText("Check for new launcher releases and auto-launch");
                String currentVersionName = "2.5";
                try {
                    currentVersionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                } catch (Exception ignored) {}
                items.add(new SubGridItem(ITEM_CHECK_UPDATE, "Check for Updates", "Check Latest Release", "Installed version: v" + currentVersionName));
                if (config.openOnStartChoice) {
                    items.add(new SubGridItem(ITEM_OPEN_START, getString(R.string.open_on_start_label), openOnStartLabel(), "App on boot"));
                }
                break;

            case CAT_SYSTEM:
                subtitle.setText("Access default home and TV system settings");
                items.add(new SubGridItem(ITEM_DEFAULT_HOME, getString(R.string.home_settings), "Default Launcher", "Choose TV home app"));
                items.add(new SubGridItem(ITEM_TV_SETTINGS, getString(R.string.tv_settings), "System Options", "Open native TV settings"));
                break;

            case CAT_ABOUT:
                subtitle.setText("Developer details, support links, and credits");
                items.add(new SubGridItem(ITEM_DEV_INFO, "Developer Info", "Rajat Shahare", "rns@cyberservices.com"));
                items.add(new SubGridItem(ITEM_TELEGRAM, "Telegram Channel", "t.me/EvaTVLauncher", "Join support channel"));
                items.add(new SubGridItem(ITEM_GITHUB, "GitHub Repository", "therajatshahare/eva-launcher", "Source code & releases"));
                items.add(new SubGridItem(ITEM_CREDITS, "Credits", "CleanYourTV by Gathin23", "Original base project"));
                break;
        }

        gridView.setLayoutManager(new GridLayoutManager(this, 2));

        boolean isLight = Config.isLightMode(this, themeMode);
        if (isLight) {
            dialogView.setBackgroundResource(R.drawable.dialog_rounded_bg_light);
            title.setTextColor(0xFF059669);
            subtitle.setTextColor(0xFF64748B);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        final String origMode = themeMode;
        dialog.setOnDismissListener(d -> {
            if (!origMode.equals(themeMode)) {
                recreate();
            }
        });

        SubGridAdapter adapter = new SubGridAdapter(this, items, (item, holder) -> {
            handleSubGridClick(item, holder, dialog);
        });

        gridView.setAdapter(adapter);
        dialog.show();

        if (dialog.getWindow() != null) {
            int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.85f);
            int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.65f);
            dialog.getWindow().setLayout(Math.max(width, (int) (550 * getResources().getDisplayMetrics().density)), maxHeight);
        }
    }

    private void handleSubGridClick(SubGridItem item, SubGridViewHolder holder, AlertDialog dialog) {
        switch (item.id) {
            case ITEM_COLUMNS:
                columns = columns >= 7 ? 4 : columns + 1;
                choices.edit().putInt("columns", columns).apply();
                changed();
                item.value = "‹ " + columns + " ›";
                if (holder != null) holder.value.setText(item.value);
                break;

            case ITEM_ROWS:
                rowsBelowDock = rowsBelowDock >= 3 ? 0 : rowsBelowDock + 1;
                choices.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, rowsBelowDock).apply();
                changed();
                item.value = "‹ " + rowsBelowDock + " ›";
                if (holder != null) holder.value.setText(item.value);
                break;

            case ITEM_DOCK:
                int idx = indexOfInt(DOCK_OPACITIES, dockOpacity);
                dockOpacity = DOCK_OPACITIES[(idx + 1) % DOCK_OPACITIES.length];
                choices.edit().putInt(Config.DOCK_OPACITY_KEY, dockOpacity).apply();
                changed();
                item.value = "‹ " + dockOpacity + "% ›";
                if (holder != null) holder.value.setText(item.value);
                break;

            case ITEM_THEME_MODE:
                int tmIdx = indexOfStr(THEME_MODES, themeMode);
                themeMode = THEME_MODES[(tmIdx + 1) % THEME_MODES.length];
                choices.edit().putString(Config.THEME_MODE_KEY, themeMode).apply();
                changed();
                item.value = "‹ " + themeModeLabel(themeMode) + " ›";
                if (holder != null) holder.value.setText(item.value);
                break;

            case ITEM_CLOCK_FORMAT:
                int cIdx = indexOfStr(CLOCK_FORMATS, clockFormat);
                clockFormat = CLOCK_FORMATS[(cIdx + 1) % CLOCK_FORMATS.length];
                choices.edit().putString(Config.CLOCK_FORMAT_KEY, clockFormat).apply();
                changed();
                item.value = "‹ " + clockFormatLabel(clockFormat) + " ›";
                if (holder != null) holder.value.setText(item.value);
                break;

            case ITEM_ANIMATIONS:
                animations = !animations;
                if (!animations) advancedEffects = false;
                choices.edit().putBoolean("animations", animations)
                        .putBoolean("advanced_effects", advancedEffects).apply();
                changed();
                item.value = animations ? getString(R.string.on) : getString(R.string.off);
                if (holder != null) holder.value.setText(item.value);
                break;

            case ITEM_ADVANCED:
                if (advancedEffects) {
                    setAdvanced(false);
                    item.value = getString(R.string.off);
                    if (holder != null) holder.value.setText(item.value);
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.advanced_effects)
                            .setMessage(R.string.advanced_effects_warning)
                            .setPositiveButton(R.string.enable, (d, w) -> {
                                setAdvanced(true);
                                item.value = getString(R.string.on);
                                if (holder != null) holder.value.setText(item.value);
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                }
                break;

            case ITEM_DEFAULT_THEME:
                File themeDir = Config.dir(this);
                if (themeDir != null) {
                    File configJson = new File(themeDir, Config.FILE_NAME);
                    if (configJson.exists()) configJson.delete();
                    File wallpaperImg = new File(themeDir, Config.WALLPAPER_NAME);
                    if (wallpaperImg.exists()) wallpaperImg.delete();
                }
                File internalConfigCopy = new File(getFilesDir(), Config.FILE_NAME);
                if (internalConfigCopy.exists()) internalConfigCopy.delete();

                wallpaperRotationMinutes = -1;
                choices.edit()
                        .remove(Config.WALLPAPER_CHOICE_KEY)
                        .remove(Config.WALLPAPER_ROTATION_KEY)
                        .remove(Config.DOCK_OPACITY_KEY)
                        .remove(Config.ROWS_BELOW_DOCK_KEY)
                        .remove(Config.CLOCK_FORMAT_KEY)
                        .remove(Config.THEME_MODE_KEY)
                        .apply();
                changed();
                Toast.makeText(this, "Default theme restored", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                break;

            case ITEM_ADD_THEME:
                dialog.dismiss();
                showThemeStoreDialog();
                break;

            case ITEM_PICK_WALLPAPER:
                dialog.dismiss();
                showWallpaperPicker();
                break;

            case ITEM_FETCH_REDDIT:
                Toast.makeText(this, getString(R.string.wallpaper_fetching_status), Toast.LENGTH_SHORT).show();
                WallpaperFetcher.fetchOnlineWallpapers(this, true, (success, msg) -> {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        }
                    });
                });
                break;

            case ITEM_WALLPAPER_ROTATION:
                int rIdx = indexOfInt(WALLPAPER_ROTATIONS, wallpaperRotationMinutes);
                wallpaperRotationMinutes = WALLPAPER_ROTATIONS[(rIdx + 1) % WALLPAPER_ROTATIONS.length];
                SharedPreferences.Editor rotEdit = choices.edit();
                if (wallpaperRotationMinutes < 0) {
                    rotEdit.remove(Config.WALLPAPER_ROTATION_KEY);
                } else {
                    rotEdit.putInt(Config.WALLPAPER_ROTATION_KEY, wallpaperRotationMinutes);
                    if (wallpaperRotationMinutes > 0) {
                        // A single picked wallpaper locks Home to one image; clear it so rotation takes effect.
                        rotEdit.remove(Config.WALLPAPER_CHOICE_KEY);
                    }
                }
                rotEdit.apply();
                changed();
                item.value = "‹ " + rotationLabel(wallpaperRotationMinutes) + " ›";
                if (holder != null) holder.value.setText(item.value);
                break;

            case ITEM_CHECK_UPDATE:
                Toast.makeText(this, "Checking for updates...", Toast.LENGTH_SHORT).show();
                UpdateManager.checkForUpdates(this, true, msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
                break;

            case ITEM_OPEN_START:
                dialog.dismiss();
                showOpenOnStartPicker();
                break;

            case ITEM_DEFAULT_HOME:
                Toast.makeText(this, R.string.home_settings_help, Toast.LENGTH_LONG).show();
                open(new Intent(Settings.ACTION_HOME_SETTINGS));
                break;

            case ITEM_TV_SETTINGS:
                open(SystemSettings.intent(this, Settings.ACTION_SETTINGS));
                break;

            case ITEM_DEV_INFO:
                Toast.makeText(this, "Developer: Rajat Shahare (rns@cyberservices.com)", Toast.LENGTH_LONG).show();
                break;

            case ITEM_TELEGRAM:
                openUrl("https://t.me/EvaTVLauncher");
                break;

            case ITEM_GITHUB:
                openUrl("https://github.com/therajatshahare/eva-launcher");
                break;

            case ITEM_CREDITS:
                openUrl("https://github.com/Gathin23/cleanyourtv");
                break;
        }
    }

    private String rotationLabel(int minutes) {
        if (minutes < 0) return getString(R.string.wallpaper_rotation_theme);
        if (minutes == 0) return getString(R.string.off);
        if (minutes == 60) return getString(R.string.wallpaper_rotation_hour);
        if (minutes == 1440) return getString(R.string.wallpaper_rotation_daily);
        return getString(R.string.wallpaper_rotation_minutes, minutes);
    }

    private String clockFormatLabel(String fmt) {
        if ("12".equals(fmt)) return getString(R.string.clock_format_12);
        if ("24".equals(fmt)) return getString(R.string.clock_format_24);
        return getString(R.string.clock_format_system);
    }

    private static String themeModeLabel(String mode) {
        if (Config.THEME_MODE_LIGHT.equals(mode)) return "Light";
        if (Config.THEME_MODE_SYSTEM.equals(mode)) return "System";
        return "Dark";
    }

    private void openUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show();
        }
    }

    private static int indexOfInt(int[] arr, int val) {
        for (int i = 0; i < arr.length; i++) if (arr[i] == val) return i;
        return 0;
    }

    private static int indexOfStr(String[] arr, String val) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(val)) return i;
        return 0;
    }

    private static final class SubGridAdapter extends RecyclerView.Adapter<SubGridViewHolder> {
        private final Activity activity;
        private final List<SubGridItem> items;
        private final OnSubGridClickListener listener;

        interface OnSubGridClickListener {
            void onClick(SubGridItem item, SubGridViewHolder holder);
        }

        SubGridAdapter(Activity activity, List<SubGridItem> items, OnSubGridClickListener listener) {
            this.activity = activity;
            this.items = items;
            this.listener = listener;
        }

        @Override
        public SubGridViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view = activity.getLayoutInflater().inflate(R.layout.item_settings_grid_card, parent, false);
            return new SubGridViewHolder(view);
        }

        @Override
        public void onBindViewHolder(SubGridViewHolder holder, int position) {
            SubGridItem item = items.get(position);
            holder.card.setClipToOutline(true);
            holder.title.setText(item.title);
            holder.value.setText(item.value);
            holder.hint.setText(item.hint);

            boolean isLight = Config.isLightMode(activity, ((LauncherSettingsActivity) activity).themeMode);
            if (isLight) {
                holder.card.setBackgroundResource(R.drawable.settings_choice_bg_light);
                holder.title.setTextColor(0xFF059669);
                holder.value.setTextColor(0xFF0F172A);
                holder.hint.setTextColor(0xFF64748B);
            }

            final float density = activity.getResources().getDisplayMetrics().density;
            holder.card.setOnFocusChangeListener((v, focused) -> {
                float scale = focused ? 1.05f : 1.00f;
                float z = focused ? 8f * density : 0f;
                v.animate()
                        .scaleX(scale)
                        .scaleY(scale)
                        .translationZ(z)
                        .setDuration(focused ? 180 : 140)
                        .setInterpolator(focused ? new DecelerateInterpolator(1.5f) : new AccelerateInterpolator())
                        .start();
                if (focused) v.bringToFront();
            });

            holder.card.setOnClickListener(v -> listener.onClick(item, holder));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class SubGridViewHolder extends RecyclerView.ViewHolder {
        final View card;
        final TextView title;
        final TextView value;
        final TextView hint;

        SubGridViewHolder(View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.subGridCard);
            title = itemView.findViewById(R.id.cardTitle);
            value = itemView.findViewById(R.id.cardValue);
            hint = itemView.findViewById(R.id.cardHint);
        }
    }

    private static final class CategoryAdapter extends RecyclerView.Adapter<CategoryViewHolder> {
        private final Activity activity;
        private final List<CategoryItem> items;
        private final OnCategoryClickListener listener;

        interface OnCategoryClickListener {
            void onClick(CategoryItem category);
        }

        CategoryAdapter(Activity activity, List<CategoryItem> items, OnCategoryClickListener listener) {
            this.activity = activity;
            this.items = items;
            this.listener = listener;
        }

        @Override
        public CategoryViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view = activity.getLayoutInflater().inflate(R.layout.item_settings_category_card, parent, false);
            return new CategoryViewHolder(view);
        }

        @Override
        public void onBindViewHolder(CategoryViewHolder holder, int position) {
            CategoryItem item = items.get(position);
            holder.card.setClipToOutline(true);
            holder.title.setText(item.title);
            holder.icon.setImageResource(item.iconRes);

            boolean isLight = Config.isLightMode(activity, ((LauncherSettingsActivity) activity).themeMode);
            if (isLight) {
                holder.card.setBackgroundResource(R.drawable.settings_choice_bg_light);
                holder.title.setTextColor(0xFF0F172A);
            }

            final float density = activity.getResources().getDisplayMetrics().density;
            holder.card.setOnFocusChangeListener((v, focused) -> {
                float scale = focused ? 1.05f : 1.00f;
                float z = focused ? 8f * density : 0f;
                v.animate()
                        .scaleX(scale)
                        .scaleY(scale)
                        .translationZ(z)
                        .setDuration(focused ? 180 : 140)
                        .setInterpolator(focused ? new DecelerateInterpolator(1.5f) : new AccelerateInterpolator())
                        .start();
                if (focused) v.bringToFront();
            });

            holder.card.setOnClickListener(v -> listener.onClick(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class CategoryViewHolder extends RecyclerView.ViewHolder {
        final View card;
        final ImageView icon;
        final TextView title;

        CategoryViewHolder(View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.categoryCard);
            icon = itemView.findViewById(R.id.categoryIcon);
            title = itemView.findViewById(R.id.categoryTitle);
        }
    }

    static final class WallpaperItem {
        final String key;
        final String label;
        final File file;
        final boolean isThemeDefault;
        final boolean isNone;

        WallpaperItem(String key, String label, File file, boolean isThemeDefault, boolean isNone) {
            this.key = key;
            this.label = label;
            this.file = file;
            this.isThemeDefault = isThemeDefault;
            this.isNone = isNone;
        }
    }

    private void showThemeStoreDialog() {
        View view = getLayoutInflater().inflate(R.layout.dialog_theme_store, null);
        if (Config.isLightMode(this, themeMode)) {
            view.setBackgroundResource(R.drawable.dialog_rounded_bg_light);
        }
        TextView subtitle = view.findViewById(R.id.storeSubtitle);
        if (subtitle != null && Config.isLightMode(this, themeMode)) {
            subtitle.setTextColor(0xFF64748B);
        }
        RecyclerView grid = view.findViewById(R.id.themeStoreGrid);
        grid.setLayoutManager(new GridLayoutManager(this, 2));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        dialog.show();

        if (dialog.getWindow() != null) {
            int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
            int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.70f);
            dialog.getWindow().setLayout(Math.max(width, (int) (600 * getResources().getDisplayMetrics().density)), maxHeight);
        }

        Toast.makeText(this, "Loading online themes...", Toast.LENGTH_SHORT).show();
        ThemeFetcher.fetchThemes(this, (success, themes, message) -> {
            runOnUiThread(() -> {
                if (!success || themes == null || themes.isEmpty()) {
                    if (subtitle != null) subtitle.setText("Could not load online themes. Check your connection.");
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (subtitle != null) subtitle.setText("Select any theme and press Apply to install in 1-click");
                grid.setAdapter(new ThemeStoreAdapter(this, themes, themeItem -> {
                    Toast.makeText(this, "Downloading " + themeItem.name + "...", Toast.LENGTH_SHORT).show();
                    ThemeFetcher.downloadAndApplyTheme(this, themeItem, (appliedSuccess, appliedMsg) -> {
                        runOnUiThread(() -> {
                            Toast.makeText(this, appliedMsg, Toast.LENGTH_LONG).show();
                            if (appliedSuccess) {
                                dialog.dismiss();
                                changed();
                            }
                        });
                    });
                }));
            });
        });
    }

    private static final class ThemeStoreAdapter extends RecyclerView.Adapter<ThemeStoreViewHolder> {
        private final Activity activity;
        private final List<ThemeFetcher.ThemeItem> items;
        private final OnThemeSelectedListener listener;

        interface OnThemeSelectedListener {
            void onSelected(ThemeFetcher.ThemeItem item);
        }

        ThemeStoreAdapter(Activity activity, List<ThemeFetcher.ThemeItem> items, OnThemeSelectedListener listener) {
            this.activity = activity;
            this.items = items;
            this.listener = listener;
        }

        @Override
        public ThemeStoreViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view = activity.getLayoutInflater().inflate(R.layout.item_theme_store_card, parent, false);
            return new ThemeStoreViewHolder(view);
        }

        @Override
        public void onBindViewHolder(ThemeStoreViewHolder holder, int position) {
            ThemeFetcher.ThemeItem item = items.get(position);
            holder.card.setClipToOutline(true);
            holder.title.setText(item.name);
            holder.author.setText("by " + item.author);
            holder.desc.setText(item.description);

            if (item.previewUrl != null && !item.previewUrl.isEmpty()) {
                new Thread(() -> {
                    Bitmap bmp = ThemeFetcher.loadBitmapFromUrl(item.previewUrl);
                    if (bmp != null) {
                        activity.runOnUiThread(() -> holder.preview.setImageBitmap(bmp));
                    }
                }).start();
            }

            final float density = activity.getResources().getDisplayMetrics().density;
            holder.card.setOnFocusChangeListener((v, focused) -> {
                float scale = focused ? 1.05f : 1.00f;
                float z = focused ? 8f * density : 0f;
                v.animate().scaleX(scale).scaleY(scale).translationZ(z)
                        .setDuration(focused ? 180 : 140)
                        .setInterpolator(focused ? new DecelerateInterpolator(1.5f) : new AccelerateInterpolator())
                        .start();
                if (focused) v.bringToFront();
            });

            holder.applyBtn.setOnClickListener(v -> listener.onSelected(item));
            holder.card.setOnClickListener(v -> listener.onSelected(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class ThemeStoreViewHolder extends RecyclerView.ViewHolder {
        final View card;
        final ImageView preview;
        final TextView title;
        final TextView author;
        final TextView desc;
        final TextView applyBtn;

        ThemeStoreViewHolder(View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.themeStoreCard);
            preview = itemView.findViewById(R.id.themePreview);
            title = itemView.findViewById(R.id.themeTitle);
            author = itemView.findViewById(R.id.themeAuthor);
            desc = itemView.findViewById(R.id.themeDesc);
            applyBtn = itemView.findViewById(R.id.applyThemeButton);
        }
    }

    private void showWallpaperPicker() {
        File dir = Config.dir(this);
        File wallpapersSubDir = dir == null ? null : new File(dir, "wallpapers");

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_wallpaper_picker, null);
        TextView titleView = dialogView.findViewById(R.id.wallpaperDialogTitle);
        TextView statusView = dialogView.findViewById(R.id.wallpaperDialogStatus);
        TextView refreshButton = dialogView.findViewById(R.id.refreshWallpapersButton);

        boolean isLight = Config.isLightMode(this, themeMode);
        if (isLight) {
            dialogView.setBackgroundResource(R.drawable.dialog_rounded_bg_light);
            if (titleView != null) titleView.setTextColor(0xFF059669);
            if (statusView != null) statusView.setTextColor(0xFF64748B);
            if (refreshButton != null) {
                refreshButton.setBackgroundResource(R.drawable.settings_choice_bg_light);
                refreshButton.setTextColor(0xFF0F172A);
            }
        }

        RecyclerView grid = dialogView.findViewById(R.id.wallpaperGrid);
        grid.setLayoutManager(new GridLayoutManager(this, 3));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        String currentChoice = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        final WallpaperGridAdapter[] adapterRef = new WallpaperGridAdapter[1];
        Runnable reloadGrid = () -> {
            List<WallpaperItem> items = buildWallpaperItems(dir, wallpapersSubDir);
            adapterRef[0].updateItems(items);
        };

        WallpaperGridAdapter adapter = new WallpaperGridAdapter(
                this,
                new ArrayList<>(),
                currentChoice,
                item -> {
                    dialog.dismiss();
                    if (item.isThemeDefault) {
                        choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                    } else {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, item.key).apply();
                    }
                    changed();
                    Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                },
                item -> confirmDeleteWallpaper(item, wallpapersSubDir, statusView, adapterRef[0], reloadGrid)
        );
        adapterRef[0] = adapter;
        grid.setAdapter(adapter);

        if (refreshButton != null) {
            final float density = getResources().getDisplayMetrics().density;
            refreshButton.setOnFocusChangeListener((v, focused) -> {
                v.animate()
                        .scaleX(focused ? 1.05f : 1.00f)
                        .scaleY(focused ? 1.05f : 1.00f)
                        .translationZ(focused ? 8f * density : 0f)
                        .setDuration(focused ? 180 : 140)
                        .setInterpolator(focused ? new DecelerateInterpolator(1.5f) : new AccelerateInterpolator())
                        .start();
            });
            refreshButton.setOnClickListener(v -> fetchWallpapersForDialog(dialog, statusView, refreshButton, reloadGrid, true));
        }

        reloadGrid.run();
        dialog.show();

        if (dialog.getWindow() != null) {
            int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
            int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.65f);
            dialog.getWindow().setLayout(Math.max(width, (int) (550 * getResources().getDisplayMetrics().density)), maxHeight);
        }

        grid.post(grid::requestFocus);
        fetchWallpapersForDialog(dialog, statusView, refreshButton, reloadGrid, false);
    }

    private void confirmDeleteWallpaper(
            WallpaperItem item,
            File wallpapersSubDir,
            TextView statusView,
            WallpaperGridAdapter adapter,
            Runnable reloadGrid
    ) {
        if (!isDeletableWallpaper(item, wallpapersSubDir)) {
            Toast.makeText(this, R.string.wallpaper_delete_builtin, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_delete_title)
                .setMessage(getString(R.string.wallpaper_delete_message, item.label))
                .setPositiveButton(R.string.wallpaper_delete_action, (d, w) -> {
                    if (item.file.delete()) {
                        WallpaperFetcher.removeCaption(
                                new File(wallpapersSubDir, WallpaperCaptions.FILE_NAME),
                                item.file.getName()
                        );
                        String active = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
                        if (item.key != null && item.key.equals(active)) {
                            choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                            changed();
                            adapter.setCurrentChoice(null);
                        }
                        reloadGrid.run();
                        if (statusView != null) {
                            statusView.setText(getString(R.string.wallpaper_deleted_status, item.label));
                        }
                        Toast.makeText(this, R.string.wallpaper_deleted, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, R.string.wallpaper_delete_failed, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static boolean isDeletableWallpaper(WallpaperItem item, File wallpapersSubDir) {
        if (item == null || item.isThemeDefault || item.isNone || item.file == null || wallpapersSubDir == null) {
            return false;
        }
        File parent = item.file.getParentFile();
        return item.file.isFile() && parent != null && wallpapersSubDir.equals(parent);
    }

    private List<WallpaperItem> buildWallpaperItems(File dir, File wallpapersSubDir) {
        List<File> images = new ArrayList<>(WallpaperRotation.images(wallpapersSubDir));
        File single = dir == null ? null : new File(dir, Config.WALLPAPER_NAME);
        if (single != null && single.isFile() && !images.contains(single)) {
            images.add(0, single);
        }
        Map<String, String> captions = WallpaperCaptions.read(wallpapersSubDir);

        List<WallpaperItem> items = new ArrayList<>();
        items.add(new WallpaperItem(null, getString(R.string.wallpaper_theme_default), single, true, false));

        for (File img : images) {
            String name = img.getName();
            String displayLabel = captions.get(name);
            if (displayLabel == null || displayLabel.isEmpty()) {
                displayLabel = fallbackWallpaperLabel(name);
            }
            items.add(new WallpaperItem(name, displayLabel, img, false, false));
        }

        items.add(new WallpaperItem("none", getString(R.string.wallpaper_none), null, false, true));
        return items;
    }

    private static String fallbackWallpaperLabel(String name) {
        if (name.startsWith("reddit_")) {
            return "Reddit Wallpaper #" + Math.abs(name.hashCode() % 1000);
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        if (base.startsWith("wh_")) {
            return "Wallhaven #" + base.substring(3);
        }
        if (base.startsWith("bing_")) {
            return "Bing Daily " + base.substring(5);
        }
        return name;
    }

    private void fetchWallpapersForDialog(
            AlertDialog dialog,
            TextView statusView,
            TextView refreshButton,
            Runnable reloadGrid,
            boolean forceRefresh
    ) {
        if (statusView != null) {
            statusView.setText(R.string.wallpaper_fetching_status);
        }
        if (refreshButton != null) {
            refreshButton.setEnabled(false);
            refreshButton.setAlpha(0.6f);
            refreshButton.setText(R.string.wallpaper_refreshing);
        }

        WallpaperFetcher.fetchOnlineWallpapers(this, forceRefresh, (success, msg) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || !dialog.isShowing()) return;
            if (refreshButton != null) {
                refreshButton.setEnabled(true);
                refreshButton.setAlpha(1.0f);
                refreshButton.setText(R.string.wallpaper_refresh);
            }
            if (statusView != null && msg != null && !msg.isEmpty()) {
                statusView.setText(msg);
            }
            if (success) {
                reloadGrid.run();
            }
        }));
    }

    private static final class WallpaperGridAdapter extends RecyclerView.Adapter<WallpaperViewHolder> {
        private final Activity activity;
        private final List<WallpaperItem> items;
        private String currentChoice;
        private final OnWallpaperSelectedListener listener;
        private final OnWallpaperLongClickListener longClickListener;

        interface OnWallpaperSelectedListener {
            void onSelected(WallpaperItem item);
        }

        interface OnWallpaperLongClickListener {
            void onLongClick(WallpaperItem item);
        }

        WallpaperGridAdapter(
                Activity activity,
                List<WallpaperItem> items,
                String currentChoice,
                OnWallpaperSelectedListener listener,
                OnWallpaperLongClickListener longClickListener
        ) {
            this.activity = activity;
            this.items = items;
            this.currentChoice = currentChoice;
            this.listener = listener;
            this.longClickListener = longClickListener;
        }

        void updateItems(List<WallpaperItem> newItems) {
            items.clear();
            items.addAll(newItems);
            notifyDataSetChanged();
        }

        void setCurrentChoice(String currentChoice) {
            this.currentChoice = currentChoice;
        }

        @Override
        public WallpaperViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view = activity.getLayoutInflater().inflate(R.layout.item_wallpaper_card, parent, false);
            return new WallpaperViewHolder(view);
        }

        @Override
        public void onBindViewHolder(WallpaperViewHolder holder, int position) {
            WallpaperItem item = items.get(position);
            holder.card.setClipToOutline(true);
            holder.name.setText(item.label);

            boolean isCurrent = (item.isThemeDefault && currentChoice == null)
                    || (!item.isThemeDefault && item.key != null && item.key.equals(currentChoice));
            holder.selectedBadge.setVisibility(isCurrent ? View.VISIBLE : View.GONE);
            holder.card.setSelected(isCurrent);

            if (item.file != null && item.file.isFile()) {
                final String filePath = item.file.getAbsolutePath();
                holder.preview.setTag(filePath);
                holder.preview.setImageDrawable(null);
                new Thread(() -> {
                    Bitmap bmp = loadThumbnail(item.file, 240, 135);
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed() || !filePath.equals(holder.preview.getTag())) {
                            if (bmp != null) bmp.recycle();
                            return;
                        }
                        if (bmp != null) {
                            holder.preview.setImageBitmap(bmp);
                        } else {
                            holder.preview.setImageResource(R.drawable.banner);
                        }
                    });
                }).start();
            } else if (item.isNone) {
                holder.preview.setTag(null);
                holder.preview.setImageResource(android.R.color.transparent);
            } else {
                holder.preview.setTag(null);
                holder.preview.setImageResource(R.drawable.banner);
            }

            final float density = activity.getResources().getDisplayMetrics().density;
            holder.card.setOnFocusChangeListener((v, focused) -> {
                float scale = focused ? 1.06f : 1.00f;
                float z = focused ? 10f * density : 0f;
                v.animate().scaleX(scale).scaleY(scale).translationZ(z)
                        .setDuration(focused ? 180 : 140)
                        .setInterpolator(focused ? new DecelerateInterpolator(1.5f) : new AccelerateInterpolator())
                        .start();
                if (focused) v.bringToFront();
            });

            holder.card.setOnClickListener(v -> listener.onSelected(item));
            holder.card.setOnLongClickListener(v -> {
                if (longClickListener != null) {
                    longClickListener.onLongClick(item);
                    return true;
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class WallpaperViewHolder extends RecyclerView.ViewHolder {
        final View card;
        final ImageView preview;
        final TextView name;
        final TextView selectedBadge;

        WallpaperViewHolder(View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.wallpaperCard);
            preview = itemView.findViewById(R.id.wallpaperPreview);
            name = itemView.findViewById(R.id.wallpaperName);
            selectedBadge = itemView.findViewById(R.id.selectedBadge);
        }
    }

    static Bitmap loadThumbnail(File file, int reqWidth, int reqHeight) {
        if (file == null || !file.isFile()) return null;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);

            options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
            options.inJustDecodeBounds = false;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (Exception e) {
            return null;
        }
    }

    static int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;
        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }

    private void showOpenOnStartPicker() {
        PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        Intent tv = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(tv, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            boolean seen = false;
            for (String[] a : apps) seen |= a[1].equals(pkg);
            if (!seen) apps.add(new String[]{r.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        String[] labels = new String[apps.size() + 1];
        labels[0] = getString(R.string.off);
        String current = choices.getString(OpenOnStart.KEY, "");
        int checked = 0;
        for (int i = 0; i < apps.size(); i++) {
            labels[i + 1] = apps.get(i)[0];
            if (apps.get(i)[1].equals(current)) checked = i + 1;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.open_on_start_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == 0) choices.edit().remove(OpenOnStart.KEY).apply();
                    else {
                        OpenOnStart.skipThisBoot(this);
                        choices.edit().putString(OpenOnStart.KEY, apps.get(which - 1)[1]).apply();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String openOnStartLabel() {
        String pkg = choices.getString(OpenOnStart.KEY, "");
        if (pkg.isEmpty()) return getString(R.string.off);
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private void changed() {
        setResult(RESULT_OK);
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY,
                choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    private void setAdvanced(boolean enabled) {
        advancedEffects = enabled;
        choices.edit().putBoolean("advanced_effects", enabled).apply();
        changed();
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }
}
