package nz.aghent.glowreel;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Movie;
import android.net.Uri;
import android.util.Log;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import java.io.File;

/** The content layers shown by {@link Crossfade}: still images, GIFs and videos. */
@SuppressWarnings("deprecation")
final class MediaLayers {

    private static final String TAG = "GlowreelLayers";
    private static final int FALLBACK_READY_MS = 1500;

    private MediaLayers() {
    }

    private static void debug(String message) {
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, message);
        }
    }

    /** A still image, or null when the file cannot be decoded. */
    static Crossfade.Layer image(Context context, File file, int width, int height, long holdMs) {
        Bitmap bitmap = MediaLibrary.decodeSampled(file, width, height);
        return bitmap == null ? null : new ImageLayer(context, bitmap, holdMs);
    }

    /** A still image layer from a bitmap decoded off the main thread. */
    static Crossfade.Layer image(Context context, Bitmap bitmap, long holdMs) {
        return bitmap == null ? null : new ImageLayer(context, bitmap, holdMs);
    }

    /** An animated GIF, or null when the file cannot be decoded. */
    static Crossfade.Layer gif(Context context, File file, long holdMs) {
        Movie movie = Movie.decodeFile(file.getAbsolutePath());
        return movie == null ? null : new GifLayer(context, movie, holdMs);
    }

    /** A GIF layer from a movie decoded off the main thread. */
    static Crossfade.Layer gif(Context context, Movie movie, long holdMs) {
        return movie == null ? null : new GifLayer(context, movie, holdMs);
    }

    /** Length of a short clip looped to reach the target, capped by maxLoops. */
    /** On TV, wide media fills the height by cropping sides; narrow media gets side bars. */
    static ImageView.ScaleType imageScaleType(boolean television, float mediaAspect,
                                              float viewAspect) {
        if (!television) {
            return ImageView.ScaleType.CENTER_CROP;
        }
        return mediaAspect >= viewAspect
                ? ImageView.ScaleType.CENTER_CROP
                : ImageView.ScaleType.FIT_CENTER;
    }

    /** X and Y scale for the video texture inside the view. */
    static float[] transformScale(float videoAspect, float viewAspect,
                                  boolean television, boolean landscapeView) {
        if (television && landscapeView) {
            // Fill the screen height: narrow clips get side bars, wide clips crop sides.
            return new float[]{videoAspect / viewAspect, 1f};
        }
        if (videoAspect > viewAspect) {
            return new float[]{videoAspect / viewAspect, 1f};
        }
        if (videoAspect < viewAspect) {
            return new float[]{1f, viewAspect / videoAspect};
        }
        return new float[]{1f, 1f};
    }

    static long loopHold(long clipMs, long targetMs, int maxLoops) {
        if (clipMs <= 0L) {
            return targetMs;
        }
        long loops = clipMs >= targetMs ? 1L : Math.max(2L, (targetMs + clipMs - 1L) / clipMs);
        loops = Math.min(loops, Math.max(1, maxLoops));
        return loops * clipMs;
    }

    static final class ImageLayer implements Crossfade.Layer {
        private final ImageView view;
        private final long holdMs;
        private Bitmap bitmap;

        ImageLayer(Context context, Bitmap bitmap, long holdMs) {
            this.bitmap = bitmap;
            this.holdMs = holdMs;
            view = new ImageView(context);
            float viewAspect = context.getResources().getDisplayMetrics().widthPixels
                    / (float) Math.max(1, context.getResources().getDisplayMetrics().heightPixels);
            view.setScaleType(imageScaleType(MediaLibrary.isTelevision(context),
                    bitmap.getWidth() / (float) bitmap.getHeight(), viewAspect));
            view.setLayoutParams(new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            view.setImageBitmap(bitmap);
        }

        @Override
        public View view() {
            return view;
        }

        @Override
        public void start(Runnable ready, Runnable failed) {
            ready.run();
        }

        @Override
        public long holdMs() {
            return holdMs;
        }

        @Override
        public void release() {
            view.setImageDrawable(null);
            if (bitmap != null) {
                bitmap.recycle();
                bitmap = null;
            }
        }
    }

    static final class GifLayer implements Crossfade.Layer {
        private final GifView view;
        private final long holdMs;

        GifLayer(Context context, Movie movie, long holdMs) {
            this.holdMs = holdMs;
            view = new GifView(context);
            view.setLayoutParams(new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            view.setFit(MediaLibrary.isTelevision(context));
            view.setMovie(movie);
        }

        @Override
        public View view() {
            return view;
        }

        @Override
        public void start(Runnable ready, Runnable failed) {
            ready.run();
        }

        @Override
        public long holdMs() {
            return holdMs;
        }

        @Override
        public void release() {
            view.clear();
        }
    }

    /**
     * One video on a TextureView with an ExoPlayer. ExoPlayer lets us pick a
     * software decoder for clips the device's hardware decoder renders as green
     * garbage.
     */
    @OptIn(markerClass = UnstableApi.class)
    static final class VideoLayer implements Crossfade.Layer {
        private final Context context;
        private final File file;
        /** Target hold for looping clips, or 0 to play the clip once. */
        private final long loopTargetMs;
        private final int maxLoops;
        private final TextureView view;
        private final Runnable readyFallback = this::notifyReady;

        private ExoPlayer player;
        private long holdMs;
        private boolean readyNotified;
        private boolean firstFrameLogged;
        private boolean failedNotified;
        private boolean retried;
        private boolean released;
        private Runnable onReady;
        private Runnable onFail;
        private Runnable onEnded;
        private int videoWidth;
        private int videoHeight;
        private float pixelWidthHeightRatio = 1f;

        VideoLayer(Context context, File file, long loopTargetMs) {
            this.context = context;
            this.file = file;
            this.loopTargetMs = loopTargetMs;
            maxLoops = Math.max(1, MediaLibrary.intConfig(context, "screensaver.max.loops", 3));
            view = new TextureView(context);
            view.setLayoutParams(new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            view.addOnLayoutChangeListener((v, left, top, right, bottom,
                    oldLeft, oldTop, oldRight, oldBottom) -> updateVideoTransform());
        }

        /**
         * A TextureView stretches its content to its bounds. Scale the content
         * so landscape clips center-crop to fill, while tall clips on a landscape
         * screen fit with side bars instead of cropping the top and bottom.
         */
        private void updateVideoTransform() {
            int viewWidth = view.getWidth();
            int viewHeight = view.getHeight();
            if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
                return;
            }
            float ratio = pixelWidthHeightRatio > 0f ? pixelWidthHeightRatio : 1f;
            float videoAspect = videoWidth * ratio / videoHeight;
            float viewAspect = (float) viewWidth / viewHeight;
            float[] scale = transformScale(videoAspect, viewAspect,
                    MediaLibrary.isTelevision(context), viewWidth > viewHeight);
            Matrix matrix = new Matrix();
            if (scale[0] != 1f || scale[1] != 1f) {
                matrix.setScale(scale[0], scale[1], viewWidth / 2f, viewHeight / 2f);
            }
            view.setTransform(matrix);
        }

        /** Runs on the main thread when the clip reaches its end. Not called for looping clips. */
        void setOnEnded(Runnable onEnded) {
            this.onEnded = onEnded;
        }

        @Override
        public View view() {
            return view;
        }

        @Override
        public void start(Runnable ready, Runnable failed) {
            onReady = ready;
            onFail = failed;
            startPlayer(MediaLibrary.useSoftwareDecoder(context, file));
        }

        private void startPlayer(boolean preferSoftware) {
            if (released) {
                return;
            }
            if (player != null) {
                player.release();
                player = null;
            }
            boolean audioEnabled = MediaLibrary.booleanConfig(context, "audio.enabled", false);
            DefaultTrackSelector trackSelector = new DefaultTrackSelector(context);
            trackSelector.setParameters(trackSelector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !audioEnabled));
            DefaultRenderersFactory renderers = new DefaultRenderersFactory(context)
                    .setEnableDecoderFallback(true)
                    .setMediaCodecSelector(
                            MediaLibrary.decoderSelector(context, file, preferSoftware));
            player = new ExoPlayer.Builder(context)
                    .setRenderersFactory(renderers)
                    .setTrackSelector(trackSelector)
                    .build();
            player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
            player.setVideoTextureView(view);
            if (audioEnabled) {
                player.setAudioAttributes(AudioAttributes.DEFAULT, true);
                player.setVolume(1f);
            } else {
                player.setVolume(0f);
            }
            player.setRepeatMode(loopTargetMs > 0 ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            player.addListener(new Player.Listener() {
                @Override
                public void onRenderedFirstFrame() {
                    if (!firstFrameLogged) {
                        firstFrameLogged = true;
                        debug("First frame " + file.getName());
                    }
                    notifyReady();
                }

                @Override
                public void onVideoSizeChanged(androidx.media3.common.VideoSize videoSize) {
                    videoWidth = videoSize.width;
                    videoHeight = videoSize.height;
                    pixelWidthHeightRatio = videoSize.pixelWidthHeightRatio;
                    updateVideoTransform();
                    debug("Video size " + file.getName() + " "
                            + videoSize.width + "x" + videoSize.height);
                }

                @Override
                public void onIsPlayingChanged(boolean isPlaying) {
                    debug("IsPlaying " + file.getName() + " " + isPlaying);
                }

                @Override
                public void onPlaybackStateChanged(int state) {
                    debug("State " + file.getName() + " " + state);
                    if (state == Player.STATE_READY && player != null && holdMs == 0) {
                        holdMs = loopTargetMs > 0
                                ? loopHold(player.getDuration(), loopTargetMs, maxLoops)
                                : Math.max(0L, player.getDuration());
                    }
                    if (state == Player.STATE_ENDED && onEnded != null) {
                        // Post so the caller can release this player without doing it
                        // from inside its own listener.
                        Runnable ended = onEnded;
                        view.post(() -> {
                            if (!released) {
                                ended.run();
                            }
                        });
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    if (isDecodingError(error) && readyNotified) {
                        // Already on screen. Advance instead of holding a black layer
                        // until the hold timer expires.
                        Log.w(TAG, "Video error after first frame " + file.getName()
                                + " (" + error.getErrorCodeName() + "), advancing");
                        fail();
                        return;
                    }
                    if (!retried && isDecodingError(error)) {
                        retried = true;
                        boolean retrySoftware = !MediaLibrary.useSoftwareDecoder(context, file);
                        Log.w(TAG, "Retrying " + file.getName() + " with "
                                + (retrySoftware ? "software" : "hardware") + " decoder");
                        view.post(() -> startPlayer(retrySoftware));
                        return;
                    }
                    Log.w(TAG, "Skipping video " + file + " (" + error.getErrorCodeName() + ")");
                    fail();
                }
            });
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)));
            player.prepare();
            player.play();
            view.removeCallbacks(readyFallback);
            view.postDelayed(readyFallback, FALLBACK_READY_MS);
            debug("Surface " + file.getName() + " available=" + view.isAvailable()
                    + " texture=" + (view.getSurfaceTexture() != null));
        }

        private static boolean isDecodingError(PlaybackException error) {
            switch (error.errorCode) {
                case PlaybackException.ERROR_CODE_DECODING_FAILED:
                case PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED:
                case PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES:
                case PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED:
                    return true;
                default:
                    return false;
            }
        }

        private void notifyReady() {
            if (readyNotified || released) {
                return;
            }
            readyNotified = true;
            view.removeCallbacks(readyFallback);
            if (player != null && holdMs == 0) {
                holdMs = loopTargetMs > 0
                        ? loopHold(player.getDuration(), loopTargetMs, maxLoops)
                        : Math.max(0L, player.getDuration());
            }
            Runnable ready = onReady;
            onReady = null;
            if (ready != null) {
                ready.run();
            }
        }

        private void fail() {
            if (failedNotified || released) {
                return;
            }
            failedNotified = true;
            Runnable failed = onFail;
            view.post(() -> {
                releasePlayer();
                if (failed != null && !released) {
                    failed.run();
                }
            });
        }

        @Override
        public long holdMs() {
            return holdMs > 0 ? holdMs : loopTargetMs;
        }

        @Override
        public void release() {
            released = true;
            onReady = null;
            onFail = null;
            onEnded = null;
            view.removeCallbacks(readyFallback);
            releasePlayer();
        }

        private void releasePlayer() {
            if (player != null) {
                player.release();
                player = null;
            }
        }
    }
}
