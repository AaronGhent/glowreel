package nz.aghent.glowreel;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Movie;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Full-screen preview of the screensaver and wallpaper media. Items crossfade.
 * D-pad right or OK advances, left goes back, back exits. The setup overlay
 * hides after a few seconds; any key shows it again.
 */
public class MainActivity extends Activity {

    private static final int OVERLAY_MS = 5000;
    private static final int IMAGE_WIDTH = 1920;
    private static final int IMAGE_HEIGHT = 1080;

    private FrameLayout root;
    private FrameLayout stage;
    private Crossfade crossfade;
    private TextView overlay;
    private TextView clock;

    private List<MediaLibrary.MediaItem> items = new ArrayList<>();
    private int index;
    private int showToken;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int intervalMs = 30_000;
    private boolean resumed;
    private boolean clockEnabled;
    private SimpleDateFormat timeFormat;

    /** Moves to the next item, after the interval or after a failed item. */
    private final Runnable goNext = () -> {
        if (resumed) {
            show(index + 1);
        }
    };

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (clockEnabled && clock != null && timeFormat != null) {
                clock.setText(timeFormat.format(new Date()));
                handler.postDelayed(this, 1000);
            }
        }
    };

    private final Runnable hideOverlay = () -> overlay.setVisibility(View.GONE);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (MediaLibrary.isTelevision(this)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        hideSystemUi();

        MediaLibrary.ensureDirs(this);
        intervalMs = MediaLibrary.slideshowIntervalMs(this);
        clockEnabled = MediaLibrary.booleanConfig(this, "clock.enabled", true);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        stage = new FrameLayout(this);
        stage.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stage);
        crossfade = new Crossfade(stage,
                MediaLibrary.fadeMs(this, "wallpaper.fade.ms"), this::onShown);

        clock = ClockView.create(this, clockEnabled);
        root.addView(clock);

        overlay = new TextView(this);
        overlay.setTextColor(Color.WHITE);
        overlay.setTextSize(20f);
        overlay.setGravity(Gravity.BOTTOM | Gravity.START);
        overlay.setPadding(40, 24, 40, 32);
        overlay.setBackgroundColor(0x99000000);
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM));
        root.addView(overlay);
        overlay.setText(R.string.loading_media);

        setContentView(root);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::finish);
        }

        timeFormat = ClockView.timeFormat(this);

        DefaultMedia.ensureAsync(this, this::loadMedia);
    }

    private void loadMedia() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        new Thread(() -> {
            final List<MediaLibrary.MediaItem> loaded = MediaLibrary.orderedMedia(this);
            handler.post(() -> applyMedia(loaded));
        }, "media-scan").start();
    }

    private void applyMedia(List<MediaLibrary.MediaItem> loaded) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        items = loaded;
        int imageCount = 0;
        int videoCount = 0;
        for (MediaLibrary.MediaItem item : items) {
            if (item.type == MediaLibrary.Type.VIDEO) {
                videoCount++;
            } else {
                imageCount++;
            }
        }

        if (items.isEmpty()) {
            overlay.setText(getString(R.string.no_media,
                    MediaLibrary.root(this).getAbsolutePath()));
            overlay.setVisibility(View.VISIBLE);
            handler.removeCallbacks(hideOverlay);
            return;
        }

        int hintRes = MediaLibrary.isTelevision(this)
                ? R.plurals.viewer_hint : R.plurals.viewer_hint_touch;
        String wallpaperText = getResources().getQuantityString(
                hintRes, imageCount, imageCount);
        String videoText = getResources().getQuantityString(
                R.plurals.video_count, videoCount, videoCount);
        overlay.setText(getString(R.string.viewer_status, wallpaperText, videoText));
        showOverlay();
        if (resumed) {
            show(0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        hideSystemUi();
        if (!items.isEmpty()) {
            show(index);
            showOverlay();
        }
        handler.removeCallbacks(clockTick);
        clockTick.run();
    }

    @Override
    protected void onPause() {
        resumed = false;
        showToken++;
        handler.removeCallbacks(goNext);
        handler.removeCallbacks(clockTick);
        handler.removeCallbacks(hideOverlay);
        crossfade.releaseAll();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        showToken++;
        handler.removeCallbacksAndMessages(null);
        crossfade.releaseAll();
        super.onDestroy();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void showOverlay() {
        overlay.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideOverlay);
        handler.postDelayed(hideOverlay, OVERLAY_MS);
    }

    private void show(int position) {
        handler.removeCallbacks(goNext);
        if (items.isEmpty()) {
            return;
        }
        index = Math.floorMod(position, items.size());
        final int shownAt = index;
        MediaLibrary.MediaItem item = items.get(index);
        final int token = ++showToken;

        if (item.type == MediaLibrary.Type.VIDEO) {
            MediaLayers.VideoLayer video = new MediaLayers.VideoLayer(this, item.file, 0);
            // Videos play once and advance when they end, unless the user has
            // already moved on.
            video.setOnEnded(() -> {
                if (resumed && index == shownAt) {
                    show(index + 1);
                }
            });
            showLayer(video, token);
            return;
        }

        new Thread(() -> {
            final Movie movie;
            final Bitmap bitmap;
            if (item.type == MediaLibrary.Type.GIF) {
                movie = Movie.decodeFile(item.file.getAbsolutePath());
                bitmap = null;
            } else {
                movie = null;
                bitmap = MediaLibrary.decodeSampled(item.file, IMAGE_WIDTH, IMAGE_HEIGHT);
            }
            handler.post(() -> {
                if (token != showToken || isFinishing() || isDestroyed()) {
                    if (bitmap != null) {
                        bitmap.recycle();
                    }
                    return;
                }
                Crossfade.Layer layer = movie != null
                        ? MediaLayers.gif(this, movie, intervalMs)
                        : MediaLayers.image(this, bitmap, intervalMs);
                showLayer(layer, token);
            });
        }, "decode-" + item.file.getName()).start();
    }

    private void showLayer(Crossfade.Layer layer, int token) {
        if (layer == null) {
            handler.postDelayed(goNext, 500);
            return;
        }
        crossfade.show(layer, () -> {
            if (token == showToken) {
                handler.postDelayed(goNext, 750);
            }
        });
    }

    /** Starts the advance timer once a layer begins to show. Videos also get a
     *  watchdog in case the player stalls without ending or reporting an error. */
    private void onShown(Crossfade.Layer layer) {
        handler.removeCallbacks(goNext);
        if (!resumed) {
            return;
        }
        long delay;
        if (layer instanceof MediaLayers.VideoLayer) {
            long hold = layer.holdMs();
            delay = hold > 0 ? hold + 5_000 : intervalMs;
        } else {
            delay = intervalMs;
        }
        handler.postDelayed(goNext, delay);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            showOverlay();
            int width = root.getWidth();
            show(event.getX() < width / 2f ? index - 1 : index + 1);
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                showOverlay();
                show(index + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                showOverlay();
                show(index - 1);
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }
}
