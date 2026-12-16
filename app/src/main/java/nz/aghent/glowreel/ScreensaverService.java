package nz.aghent.glowreel;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Movie;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Google TV screensaver: plays a shuffled playlist of videos, GIFs and images
 * from both media trees. Each change crossfades. Videos loop to the target
 * hold; stills and animated GIFs hold for the same time. A digital clock sits
 * in the top-right corner.
 *
 * config.properties keys:
 *   screensaver.video.seconds=30   how long each clip stays on screen
 *   screensaver.fade.ms=2000       crossfade duration between items (0 to 3000)
 *   screensaver.decoder=auto       auto, software or hardware video decoding
 */
public class ScreensaverService extends DreamService {

    private static final String TAG = "GlowreelScreensaver";
    private static final int DEFAULT_DURATION_SECONDS = 30;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (clockEnabled && clock != null && timeFormat != null) {
                clock.setText(timeFormat.format(new Date()));
                handler.postDelayed(this, 1000);
            }
        }
    };
    private final Runnable advanceItem = this::playNext;

    private FrameLayout root;
    private FrameLayout stage;
    private Crossfade crossfade;
    private TextView message;
    private TextView clock;
    private SimpleDateFormat timeFormat;

    private List<MediaLibrary.MediaItem> items;
    private int itemIndex;
    private int showToken;
    private boolean randomOrder;
    private int durationMs;
    private boolean dreaming;
    private boolean clockEnabled;

    @Override
    public void onCreate() {
        super.onCreate();
        setFullscreen(true);
        setScreenBright(true);
        MediaLibrary.ensureDirs(this);
        clockEnabled = MediaLibrary.booleanConfig(this, "clock.enabled", true);

        durationMs = Math.max(5, MediaLibrary.intConfig(
                this, "screensaver.video.seconds", DEFAULT_DURATION_SECONDS)) * 1000;

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        stage = new FrameLayout(this);
        stage.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stage);
        crossfade = new Crossfade(stage,
                MediaLibrary.fadeMs(this, "screensaver.fade.ms"), this::onShown);

        message = new TextView(this);
        message.setTextColor(Color.WHITE);
        message.setTextSize(26f);
        message.setGravity(Gravity.CENTER);
        message.setPadding(48, 48, 48, 48);
        message.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        message.setVisibility(View.GONE);
        root.addView(message);

        clock = ClockView.create(this, clockEnabled);
        root.addView(clock);

        timeFormat = ClockView.timeFormat(this);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (getWindow() != null) {
            setContentView(root);
        } else {
            Log.w(TAG, "Dream window was null in onDreamingStarted");
        }
        dreaming = true;

        handler.removeCallbacks(clockTick);
        clockTick.run();

        DefaultMedia.ensureAsync(this, this::startMedia);
    }

    private void startMedia() {
        if (!dreaming) {
            return;
        }
        final int token = showToken;
        final int minShortSide = MediaLibrary.intConfig(this, "screensaver.min.shortside", 0);
        new Thread(() -> {
            final boolean random = MediaLibrary.playOrder(this)
                    == MediaLibrary.PlayOrder.RANDOM;
            List<MediaLibrary.MediaItem> loaded = MediaLibrary.orderedMedia(this);
            if (minShortSide > 0) {
                List<MediaLibrary.MediaItem> playable = new ArrayList<>();
                for (MediaLibrary.MediaItem item : loaded) {
                    if (item.type != MediaLibrary.Type.VIDEO
                            || MediaLibrary.videoShortSide(item.file) >= minShortSide) {
                        playable.add(item);
                    }
                }
                Log.i(TAG, "Media: " + playable.size() + "/" + loaded.size()
                        + " (min short side " + minShortSide + ")");
                loaded = playable;
            }
            final List<MediaLibrary.MediaItem> result = loaded;
            handler.post(() -> {
                if (!dreaming || token != showToken) {
                    return;
                }
                randomOrder = random;
                items = result;
                itemIndex = 0;
                if (items.isEmpty()) {
                    showNoMedia();
                } else {
                    playNext();
                }
            });
        }, "media-scan").start();
    }

    private void playNext() {
        if (!dreaming || items == null || items.isEmpty()) {
            return;
        }
        handler.removeCallbacks(advanceItem);
        MediaLibrary.MediaItem item = nextItem();
        Log.i(TAG, "Showing " + item.type + " " + item.file.getName());
        message.setVisibility(View.GONE);
        final int token = ++showToken;

        if (item.type == MediaLibrary.Type.VIDEO) {
            showLayer(new MediaLayers.VideoLayer(this, item.file, durationMs), token);
            return;
        }

        final int width = getResources().getDisplayMetrics().widthPixels;
        final int height = getResources().getDisplayMetrics().heightPixels;
        new Thread(() -> {
            final Movie movie;
            final Bitmap bitmap;
            if (item.type == MediaLibrary.Type.GIF) {
                movie = Movie.decodeFile(item.file.getAbsolutePath());
                bitmap = null;
            } else {
                movie = null;
                bitmap = MediaLibrary.decodeSampled(item.file, width, height);
            }
            handler.post(() -> {
                if (!dreaming || token != showToken) {
                    if (bitmap != null) {
                        bitmap.recycle();
                    }
                    return;
                }
                Crossfade.Layer layer = movie != null
                        ? MediaLayers.gif(this, movie, durationMs)
                        : MediaLayers.image(this, bitmap, durationMs);
                showLayer(layer, token);
            });
        }, "decode-" + item.file.getName()).start();
    }

    private void showLayer(Crossfade.Layer layer, int token) {
        if (layer == null) {
            handler.postDelayed(advanceItem, 500);
            return;
        }
        crossfade.show(layer, () -> {
            if (dreaming && token == showToken) {
                handler.postDelayed(advanceItem, 750);
            }
        });
    }

    /** Starts the timer for the next item once a layer begins to show. */
    private void onShown(Crossfade.Layer layer) {
        if (!dreaming) {
            return;
        }
        handler.removeCallbacks(advanceItem);
        handler.postDelayed(advanceItem, layer.holdMs());
    }

    private MediaLibrary.MediaItem nextItem() {
        if (itemIndex >= items.size()) {
            if (randomOrder) {
                Collections.shuffle(items);
            }
            itemIndex = 0;
        }
        return items.get(itemIndex++);
    }

    private void showNoMedia() {
        crossfade.releaseAll();
        message.setText(getString(R.string.no_screensaver_media,
                MediaLibrary.screensaverDir(this).getAbsolutePath()));
        message.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDreamingStopped() {
        dreaming = false;
        showToken++;
        handler.removeCallbacksAndMessages(null);
        crossfade.releaseAll();
        super.onDreamingStopped();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        crossfade.releaseAll();
        super.onDestroy();
    }
}
