package nz.aghent.glowreel;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Movie;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.SurfaceHolder;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * Live wallpaper that cycles images, GIFs, videos and WebMs from both media
 * trees.
 *
 * On Google TV the stock launcher may ignore live wallpapers; it works on
 * launchers that honour the standard WallpaperService.
 */
@SuppressWarnings("deprecation")
public class WallpaperSlideshowService extends WallpaperService {

    private static final String TAG = "GlowreelWallpaper";
    private static final int GIF_FRAME_MS = 33;

    @Override
    public Engine onCreateEngine() {
        return new SlideshowEngine();
    }

    private final class SlideshowEngine extends Engine {

        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

        private List<MediaLibrary.MediaItem> items;
        private int index;
        private int showToken;
        private int width = 1920;
        private int height = 1080;
        private int intervalMs = 30_000;
        private boolean shuffleOrder;
        private boolean visible;
        private boolean surfaceReady;
        private boolean started;
        private int skips;

        private Bitmap currentBitmap;
        private Movie currentGif;
        private long gifStart;
        private MediaPlayer player;

        private final Runnable advance = () -> {
            skips = 0;
            bumpIndex();
            releaseCurrent();
            startCurrent();
        };

        private final Runnable gifFrame = new Runnable() {
            @Override
            public void run() {
                if (!visible || currentGif == null) {
                    return;
                }
                drawGifFrame();
                handler.postDelayed(this, GIF_FRAME_MS);
            }
        };

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            setOffsetNotificationsEnabled(false);
            intervalMs = MediaLibrary.slideshowIntervalMs(WallpaperSlideshowService.this);
        }

        @Override
        public void onVisibilityChanged(boolean isVisible) {
            visible = isVisible;
            if (visible) {
                // Reload each time the wallpaper is shown, so imports made while it
                // was hidden appear without restarting the service.
                items = null;
                releaseCurrent();
                final int token = ++showToken;
                new Thread(() -> {
                    final boolean shuffle = MediaLibrary.playOrder(WallpaperSlideshowService.this)
                            == MediaLibrary.PlayOrder.RANDOM;
                    final List<MediaLibrary.MediaItem> loaded =
                            MediaLibrary.orderedMedia(WallpaperSlideshowService.this);
                    handler.post(() -> {
                        if (token != showToken || !visible) {
                            return;
                        }
                        shuffleOrder = shuffle;
                        items = loaded;
                        index = 0;
                        skips = 0;
                        startCurrent();
                    });
                }, "wallpaper-scan").start();
            } else {
                releaseCurrent();
            }
        }

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            surfaceReady = true;
            startCurrent();
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int newWidth, int newHeight) {
            super.onSurfaceChanged(holder, format, newWidth, newHeight);
            width = Math.max(1, newWidth);
            height = Math.max(1, newHeight);
            if (started) {
                if (currentGif != null) {
                    drawGifFrame();
                } else if (currentBitmap != null) {
                    drawImage();
                }
            }
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            surfaceReady = false;
            visible = false;
            releaseCurrent();
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onDestroy() {
            handler.removeCallbacksAndMessages(null);
            releaseCurrent();
            super.onDestroy();
        }

        private void startCurrent() {
            if (!visible || !surfaceReady || started || items == null || items.isEmpty()) {
                return;
            }
            MediaLibrary.MediaItem item = items.get(index % items.size());
            started = true;
            final int token = ++showToken;
            switch (item.type) {
                case VIDEO:
                    startVideo(item.file);
                    break;
                case GIF:
                    decodeGif(item.file, token);
                    break;
                case IMAGE:
                    decodeImage(item.file, token);
                    break;
            }
            scheduleNext();
        }

        private void scheduleNext() {
            handler.removeCallbacks(advance);
            if (started) {
                // Reread so a change in the setup screen applies without resetting the wallpaper.
                intervalMs = MediaLibrary.slideshowIntervalMs(WallpaperSlideshowService.this);
                handler.postDelayed(advance, intervalMs);
            }
        }

        private void startVideo(File file) {
            SurfaceHolder holder = getSurfaceHolder();
            if (!holder.getSurface().isValid()) {
                started = false;
                handler.postDelayed(this::startCurrent, 100);
                return;
            }
            boolean audioEnabled = MediaLibrary.booleanConfig(WallpaperSlideshowService.this, "audio.enabled", false);
            player = new MediaPlayer();
            player.setVolume(audioEnabled ? 1f : 0f, audioEnabled ? 1f : 0f);
            player.setLooping(true);
            player.setOnPreparedListener(mp -> {
                if (!visible || player != mp) {
                    return;
                }
                try {
                    mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                } catch (RuntimeException ignored) {
                    // Some decoders do not support scaling modes.
                }
                mp.start();
            });
            player.setOnErrorListener((mp, what, extra) -> {
                if (player != mp) {
                    return true;
                }
                Log.w(TAG, "Skipping video " + file + " (what=" + what + ", extra=" + extra + ")");
                skipCurrent();
                return true;
            });
            try {
                player.setDataSource(file.getAbsolutePath());
                player.setSurface(holder.getSurface());
                player.prepareAsync();
            } catch (IOException | RuntimeException error) {
                Log.w(TAG, "Could not prepare " + file, error);
                skipCurrent();
            }
        }

        private void decodeGif(File file, int token) {
            new Thread(() -> {
                Movie movie = Movie.decodeFile(file.getAbsolutePath());
                handler.post(() -> {
                    if (token != showToken || !started || !visible) {
                        return;
                    }
                    if (movie == null) {
                        Log.w(TAG, "Could not decode GIF " + file);
                        skipCurrent();
                        return;
                    }
                    currentGif = movie;
                    gifStart = SystemClock.uptimeMillis();
                    drawGifFrame();
                    handler.postDelayed(gifFrame, GIF_FRAME_MS);
                });
            }, "wallpaper-gif").start();
        }

        private void decodeImage(File file, int token) {
            new Thread(() -> {
                Bitmap bitmap = decodeSampled(file);
                handler.post(() -> {
                    if (token != showToken || !started || !visible) {
                        if (bitmap != null) {
                            bitmap.recycle();
                        }
                        return;
                    }
                    if (bitmap == null) {
                        skipCurrent();
                        return;
                    }
                    currentBitmap = bitmap;
                    drawImage();
                });
            }, "wallpaper-image").start();
        }

        private void skipCurrent() {
            handler.removeCallbacks(advance);
            bumpIndex();
            releaseCurrent();
            if (items == null || ++skips >= items.size()) {
                skips = 0;
                drawBlack();
                return;
            }
            startCurrent();
        }

        private void bumpIndex() {
            if (items == null || items.isEmpty()) {
                return;
            }
            index++;
            if (index >= items.size()) {
                if (shuffleOrder) {
                    Collections.shuffle(items);
                }
                index = 0;
            }
        }

        private void releaseCurrent() {
            handler.removeCallbacks(advance);
            handler.removeCallbacks(gifFrame);
            showToken++;
            started = false;
            currentGif = null;
            if (player != null) {
                try {
                    player.stop();
                } catch (RuntimeException ignored) {
                    // Not started.
                }
                player.release();
                player = null;
            }
            if (currentBitmap != null) {
                currentBitmap.recycle();
                currentBitmap = null;
            }
        }

        private void drawImage() {
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas == null) {
                    return;
                }
                canvas.drawColor(Color.BLACK);
                if (currentBitmap != null) {
                    drawCenterCrop(canvas, currentBitmap);
                }
            } finally {
                if (canvas != null) {
                    holder.unlockCanvasAndPost(canvas);
                }
            }
        }

        private void drawGifFrame() {
            if (currentGif == null) {
                return;
            }
            GifView.advance(currentGif, SystemClock.uptimeMillis() - gifStart);
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas == null) {
                    return;
                }
                canvas.drawColor(Color.BLACK);
                GifView.drawCentered(canvas, currentGif, width, height);
            } finally {
                if (canvas != null) {
                    holder.unlockCanvasAndPost(canvas);
                }
            }
        }

        private void drawBlack() {
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas != null) {
                    canvas.drawColor(Color.BLACK);
                }
            } finally {
                if (canvas != null) {
                    holder.unlockCanvasAndPost(canvas);
                }
            }
        }

        private void drawCenterCrop(Canvas canvas, Bitmap bitmap) {
            float scale = Math.max((float) width / bitmap.getWidth(),
                    (float) height / bitmap.getHeight());
            float drawWidth = bitmap.getWidth() * scale;
            float drawHeight = bitmap.getHeight() * scale;
            int left = Math.round((width - drawWidth) / 2f);
            int top = Math.round((height - drawHeight) / 2f);
            Rect destination = new Rect(left, top, left + Math.round(drawWidth), top + Math.round(drawHeight));
            canvas.drawBitmap(bitmap, null, destination, paint);
        }

        private Bitmap decodeSampled(File file) {
            return MediaLibrary.decodeSampled(file, width, height);
        }
    }
}
