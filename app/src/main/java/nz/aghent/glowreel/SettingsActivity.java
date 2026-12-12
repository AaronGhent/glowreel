package nz.aghent.glowreel;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** In-app setup screen for media folders, the clock and the preview. */
@SuppressLint("SetTextI18n")
@SuppressWarnings("deprecation")
public class SettingsActivity extends Activity {

    private static final int REQUEST_TREE = 1;

    private static final int COLOR_BG = 0xFF0B0B0B;
    private static final int COLOR_TEXT = 0xFFF2F2F2;
    private static final int COLOR_MUTED = 0xFF9A9A9A;
    private static final int COLOR_ACCENT = 0xFFF5A623;
    private static final int COLOR_ERROR = 0xFFFF6B6B;
    private static final int COLOR_CHEVRON = 0xFF6E6E6E;

    private TextView status;
    private ProgressBar statusProgress;
    private Switch clock;
    private boolean importing;

    private final List<View> rows = new ArrayList<>();
    private View firstRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        clock.setChecked(MediaLibrary.booleanConfig(this, "clock.enabled", true));
        clock.setOnCheckedChangeListener((buttonView, isChecked) ->
                MediaLibrary.setBooleanConfig(this, "clock.enabled", isChecked));
        refreshStatus();
        // The launcher opens this screen, and the live wallpaper never copies the clips.
        DefaultMedia.ensureAsync(this, () -> {
            if (!isFinishing() && !isDestroyed()) {
                refreshStatus();
            }
        });
        int entrance = playEntrance();
        if (firstRow != null) {
            firstRow.postDelayed(firstRow::requestFocus, entrance + 40L);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!importing) {
            refreshStatus();
        }
    }

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(COLOR_BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout canvas = new FrameLayout(this);
        canvas.setClipChildren(false);
        scroll.addView(canvas, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int contentWidth = Math.max(dp(280),
                Math.min(screenWidth - dp(96), dp(1100)));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setPadding(0, dp(40), 0, dp(40));

        FrameLayout.LayoutParams contentParams = new FrameLayout.LayoutParams(
                contentWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        contentParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        canvas.addView(content, contentParams);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(56), dp(56));
        logoParams.rightMargin = dp(16);
        header.addView(logo, logoParams);

        header.addView(text(getString(R.string.app_name), 40, COLOR_TEXT));
        content.addView(header);

        TextView intro = text(getString(R.string.settings_subtitle), 18, COLOR_MUTED);
        intro.setPadding(0, dp(10), 0, dp(26));
        content.addView(intro);

        addSection(content, R.string.settings_section_media);
        addActionRow(content, R.drawable.ic_folder,
                getString(R.string.settings_add_folder),
                getString(R.string.settings_add_folder_hint),
                this::pickFolder);
        addStatusRow(content);

        addSection(content, R.string.settings_section_display);
        clock = addToggleRow(content, R.drawable.ic_clock,
                getString(R.string.settings_clock),
                getString(R.string.settings_clock_hint));
        addActionRow(content, R.drawable.ic_play,
                getString(R.string.settings_preview),
                getString(R.string.settings_preview_hint),
                () -> startActivity(new Intent(this, MainActivity.class)));

        addSection(content, R.string.settings_section_system);
        addActionRow(content, R.drawable.ic_tv,
                getString(R.string.settings_set_screensaver),
                getString(R.string.settings_set_screensaver_hint),
                this::setScreensaver);
        addActionRow(content, R.drawable.ic_wallpaper,
                getString(R.string.settings_set_wallpaper),
                getString(R.string.settings_set_wallpaper_hint),
                this::setLiveWallpaper);
        addActionRow(content, R.drawable.ic_settings,
                getString(R.string.settings_open_settings),
                getString(R.string.settings_open_settings_hint),
                this::openScreensaverSettings);

        TextView note = text(getString(R.string.settings_note), 15, COLOR_MUTED);
        note.setPadding(dp(8), dp(28), 0, 0);
        content.addView(note);

        return root;
    }

    private void addSection(LinearLayout parent, int labelRes) {
        TextView label = text(getString(labelRes), 15, COLOR_MUTED);
        label.setPadding(dp(8), dp(18), 0, dp(10));
        parent.addView(label);
    }

    private void addActionRow(LinearLayout parent, int iconRes, String title, String subtitle,
                              Runnable action) {
        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chevron.setColorFilter(COLOR_CHEVRON);

        LinearLayout row = buildRow(parent, iconRes, title, subtitle, chevron);
        row.setOnClickListener(view -> action.run());
    }

    private Switch addToggleRow(LinearLayout parent, int iconRes, String title, String subtitle) {
        Switch toggle = new Switch(this);
        toggle.setFocusable(false);
        toggle.setClickable(false);
        toggle.setThumbTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{COLOR_ACCENT, 0xFFBDBDBD}));
        toggle.setTrackTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{0x66F5A623, 0x33FFFFFF}));

        LinearLayout row = buildRow(parent, iconRes, title, subtitle, toggle);
        row.setOnClickListener(view -> toggle.toggle());
        return toggle;
    }

    private LinearLayout buildRow(LinearLayout parent, int iconRes, String title, String subtitle,
                                  View trailing) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.settings_row_bg);
        row.setPadding(dp(24), dp(16), dp(24), dp(16));
        row.setMinimumHeight(dp(84));
        row.setFocusable(true);
        row.setClickable(true);
        row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        row.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(20));
            }
        });
        attachFocus(row);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(30), dp(30));
        iconParams.rightMargin = dp(20);
        row.addView(icon, iconParams);

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.setGravity(Gravity.CENTER_VERTICAL);
        textColumn.addView(text(title, 18, COLOR_TEXT));

        TextView subtitleView = text(subtitle, 15, COLOR_MUTED);
        subtitleView.setPadding(0, dp(3), 0, 0);
        textColumn.addView(subtitleView);

        row.addView(textColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (trailing != null) {
            LinearLayout.LayoutParams trailingParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            trailingParams.leftMargin = dp(16);
            row.addView(trailing, trailingParams);
        }

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(12);
        parent.addView(row, rowParams);

        rows.add(row);
        if (firstRow == null) {
            firstRow = row;
        }
        return row;
    }

    private void attachFocus(View row) {
        row.setOnFocusChangeListener((view, hasFocus) -> {
            float scale = hasFocus ? 1.04f : 1f;
            float lift = hasFocus ? dp(10) : 0f;
            view.animate()
                    .scaleX(scale)
                    .scaleY(scale)
                    .translationZ(lift)
                    .setDuration(hasFocus ? 180 : 140)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        });
    }

    private int playEntrance() {
        int delay = 0;
        for (View row : rows) {
            row.setAlpha(0f);
            row.setTranslationY(dp(14));
            row.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            delay += 45;
        }
        return delay + 240;
    }

    private void addStatusRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(2), dp(8), dp(16));

        statusProgress = new ProgressBar(this);
        statusProgress.setIndeterminate(true);
        statusProgress.setIndeterminateTintList(ColorStateList.valueOf(COLOR_ACCENT));
        statusProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(22), dp(22));
        progressParams.rightMargin = dp(12);
        row.addView(statusProgress, progressParams);

        status = text("", 16, COLOR_MUTED);
        row.addView(status, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        parent.addView(row);
    }

    private TextView text(String value, float size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void pickFolder() {
        if (importing) {
            setError(getString(R.string.settings_import_busy));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        ResolveInfo resolved = getPackageManager().resolveActivity(intent, 0);
        if (resolved == null || resolved.activityInfo == null
                || resolved.activityInfo.packageName.startsWith(
                        "com.android.tv.frameworkpackagestubs")) {
            // Some TV builds ship a stub instead of a document picker.
            setError(getString(R.string.settings_no_picker));
            return;
        }
        try {
            startActivityForResult(intent, REQUEST_TREE);
        } catch (ActivityNotFoundException error) {
            setError(getString(R.string.settings_no_picker));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_TREE || resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri tree = data.getData();
        if (tree == null) {
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(
                    tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            // The provider may not support persistence; the import can still run now.
        }
        startImport(tree);
    }

    private void startImport(Uri tree) {
        importing = true;
        setImporting(true);
        setStatus(getString(R.string.settings_importing));
        MediaImporter.importTree(this, tree, result -> {
            importing = false;
            setImporting(false);
            switch (result.status) {
                case OK:
                    setStatus(getResources().getQuantityString(
                            R.plurals.settings_import_done, result.copied,
                            result.copied, result.skipped) + "\n" + countsText());
                    break;
                case BUSY:
                    setError(getString(R.string.settings_import_busy));
                    break;
                case UNREADABLE:
                    setError(getString(R.string.settings_import_unreadable));
                    break;
                case OUT_OF_SPACE:
                    setError(getString(R.string.settings_import_no_space));
                    break;
                default:
                    setError(getString(R.string.settings_import_failed,
                            result.detail == null ? "" : result.detail));
                    break;
            }
        });
    }

    private void refreshStatus() {
        if (importing) {
            return;
        }
        setStatus(countsText());
    }

    /** Counts every item across both trees, so WebMs in wallpapers/webm are included. */
    private String countsText() {
        int videos = 0;
        int images = 0;
        for (MediaLibrary.MediaItem item : MediaLibrary.allMedia(this)) {
            if (item.type == MediaLibrary.Type.VIDEO) {
                videos++;
            } else {
                images++;
            }
        }
        return getResources().getQuantityString(
                R.plurals.settings_counts, videos, videos, images);
    }

    private void setStatus(String value) {
        updateStatus(value, COLOR_MUTED);
    }

    private void setError(String value) {
        updateStatus(value, COLOR_ERROR);
    }

    private void updateStatus(String value, int color) {
        if (status == null) {
            return;
        }
        status.setText(value);
        status.setTextColor(color);
        status.setAlpha(0f);
        status.animate().alpha(1f).setDuration(180)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    private void setImporting(boolean active) {
        if (statusProgress == null) {
            return;
        }
        statusProgress.animate().cancel();
        if (active) {
            statusProgress.setVisibility(View.VISIBLE);
            statusProgress.setAlpha(0f);
            statusProgress.animate().alpha(1f).setDuration(180).start();
        } else {
            statusProgress.animate().alpha(0f).setDuration(120)
                    .withEndAction(() -> statusProgress.setVisibility(View.GONE)).start();
        }
    }

    private void setScreensaver() {
        ComponentName component = new ComponentName(this, ScreensaverService.class);
        String flat = component.flattenToShortString();
        if (checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                != PackageManager.PERMISSION_GRANTED) {
            showScreensaverPermission();
            return;
        }
        try {
            Settings.Secure.putString(getContentResolver(), "screensaver_components", flat);
            String current = Settings.Secure.getString(
                    getContentResolver(), "screensaver_components");
            if (current != null && current.contains(flat)) {
                // Turn on the dream triggers too, as the README's manual steps do.
                Settings.Secure.putInt(getContentResolver(), "screensaver_enabled", 1);
                Settings.Secure.putInt(getContentResolver(), "screensaver_activate_on_sleep", 1);
                toast(getString(R.string.settings_screensaver_done));
            } else {
                toast(getString(R.string.settings_screensaver_failed));
            }
        } catch (SecurityException error) {
            showScreensaverPermission();
        }
    }

    private void showScreensaverPermission() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_set_screensaver)
                .setMessage(R.string.settings_screensaver_permission)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void setLiveWallpaper() {
        Intent intent = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        intent.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                new ComponentName(this, WallpaperSlideshowService.class));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            toast(getString(R.string.settings_wallpaper_unavailable));
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void openScreensaverSettings() {
        try {
            startActivity(new Intent("android.settings.DREAM_SETTINGS"));
            return;
        } catch (ActivityNotFoundException ignored) {
            // Google TV does not expose that action.
        }
        try {
            startActivity(new Intent().setComponent(new ComponentName(
                    "com.android.tv.settings", "com.android.tv.settings.MainSettings")));
        } catch (ActivityNotFoundException ignored) {
            setError(getString(R.string.settings_open_settings_failed));
        }
    }
}
