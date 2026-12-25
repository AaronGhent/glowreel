package nz.aghent.glowreel;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Movie;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.List;

/**
 * Live wallpaper that cycles images, GIFs, videos and WebMs from both media
 * trees, crossfading with an EGL/OpenGL compositor.
 *
 * On Google TV the stock launcher may ignore live wallpapers; it works on
 * launchers that honour the standard WallpaperService.
 */
@SuppressWarnings("deprecation")
public class WallpaperSlideshowService extends WallpaperService {

    private static final String TAG = "GlowreelWallpaper";
    private static final int GIF_FRAME_MS = 33;
    private static final int FADE_FRAME_MS = 16;

    private static final String VERTEX_SHADER =
            "attribute vec4 aPos;\n" +
            "varying vec2 vUv;\n" +
            "void main() {\n" +
            "  gl_Position = aPos;\n" +
            "  vUv = aPos.xy * 0.5 + 0.5;\n" +
            "}\n";

    private static final String FRAGMENT_SHADER_2D =
            "precision mediump float;\n" +
            "uniform sampler2D uTex;\n" +
            "uniform vec2 uCrop;\n" +
            "uniform float uAlpha;\n" +
            "varying vec2 vUv;\n" +
            "void main() {\n" +
            "  vec2 st = vec2(vUv.x, 1.0 - vUv.y);\n" +
            "  st = (st - 0.5) * uCrop + 0.5;\n" +
            "  vec4 c = texture2D(uTex, st);\n" +
            "  gl_FragColor = vec4(c.rgb, c.a * uAlpha);\n" +
            "}\n";

    private static final String FRAGMENT_SHADER_OES =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES uTex;\n" +
            "uniform mat4 uTexMatrix;\n" +
            "uniform vec2 uCrop;\n" +
            "uniform float uAlpha;\n" +
            "varying vec2 vUv;\n" +
            "void main() {\n" +
            "  vec2 st = (vUv - 0.5) * uCrop + 0.5;\n" +
            "  st = (uTexMatrix * vec4(st, 0.0, 1.0)).xy;\n" +
            "  vec4 c = texture2D(uTex, st);\n" +
            "  gl_FragColor = vec4(c.rgb, c.a * uAlpha);\n" +
            "}\n";

    @Override
    public Engine onCreateEngine() {
        return new SlideshowEngine();
    }

    private final class SlideshowEngine extends Engine {

        private final Handler handler = new Handler(Looper.getMainLooper());
        private final FloatBuffer quad;

        private List<MediaLibrary.MediaItem> items;
        private int index;
        private int width = 1920;
        private int height = 1080;
        private int intervalMs = 30_000;
        private boolean shuffleOrder;
        private boolean visible;
        private boolean surfaceReady;
        private boolean glReady;
        private boolean fading;
        private boolean renderScheduled;
        private boolean gifTickScheduled;
        private long fadeStartMs;
        private int fadeMs;
        private int skips;
        private LayerSlot current;
        private LayerSlot pending;
        private LayerSlot outgoing;

        private EGLDisplay eglDisplay;
        private EGLContext eglContext;
        private EGLSurface eglSurface;
        private GlProgram program2d;
        private GlProgram programOes;

        SlideshowEngine() {
            quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder())
                    .asFloatBuffer();
            quad.put(new float[]{-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f}).position(0);
        }

        private final Runnable advance = new Runnable() {
            @Override
            public void run() {
                if (!visible || items == null || items.isEmpty()) {
                    return;
                }
                if (fading) {
                    handler.postDelayed(this, 100);
                    return;
                }
                skips = 0;
                bumpIndex();
                startNext();
            }
        };

        private final Runnable gifTick = new Runnable() {
            @Override
            public void run() {
                gifTickScheduled = false;
                if (!visible) {
                    return;
                }
                boolean any = false;
                for (LayerSlot slot : new LayerSlot[]{current, outgoing}) {
                    if (slot != null && slot.movie != null && !slot.released) {
                        any = true;
                        drawGifFrame(slot);
                        uploadGif(slot);
                    }
                }
                if (any) {
                    requestRender(0);
                    scheduleGifTick();
                }
            }
        };

        private final Runnable renderRunnable = () -> {
            renderScheduled = false;
            renderFrame();
        };

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            setOffsetNotificationsEnabled(false);
            intervalMs = MediaLibrary.slideshowIntervalMs(WallpaperSlideshowService.this);
            fadeMs = MediaLibrary.fadeMs(
                    WallpaperSlideshowService.this, "wallpaper.fade.ms");
        }

        @Override
        public void onVisibilityChanged(boolean isVisible) {
            visible = isVisible;
            if (visible) {
                releaseLayers();
                final int token = ++scanToken;
                new Thread(() -> {
                    final boolean shuffle = MediaLibrary.playOrder(WallpaperSlideshowService.this)
                            == MediaLibrary.PlayOrder.RANDOM;
                    final List<MediaLibrary.MediaItem> loaded =
                            MediaLibrary.orderedMedia(WallpaperSlideshowService.this);
                    handler.post(() -> {
                        if (token != scanToken || !visible) {
                            return;
                        }
                        shuffleOrder = shuffle;
                        items = loaded;
                        index = 0;
                        skips = 0;
                        startNext();
                    });
                }, "wallpaper-scan").start();
            } else {
                releaseLayers();
            }
        }

        private int scanToken;

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            surfaceReady = true;
            if (ensureGl()) {
                startNext();
                requestRender(0);
            }
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int newWidth, int newHeight) {
            super.onSurfaceChanged(holder, format, newWidth, newHeight);
            width = Math.max(1, newWidth);
            height = Math.max(1, newHeight);
            updateCrop(current);
            updateCrop(outgoing);
            updateCrop(pending);
            requestRender(0);
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            surfaceReady = false;
            releaseLayers();
            destroyGl();
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onDestroy() {
            handler.removeCallbacksAndMessages(null);
            releaseLayers();
            destroyGl();
            super.onDestroy();
        }

        private void startNext() {
            if (!visible || !surfaceReady || !glReady || items == null || items.isEmpty()
                    || pending != null) {
                return;
            }
            MediaLibrary.MediaItem item = items.get(index % items.size());
            if (item.type == MediaLibrary.Type.VIDEO) {
                LayerSlot slot = new LayerSlot(item, createTexture(true), true);
                pending = slot;
                startVideo(slot);
            } else {
                LayerSlot slot = new LayerSlot(item, createTexture(false), false);
                pending = slot;
                new Thread(() -> {
                    if (item.type == MediaLibrary.Type.GIF) {
                        Movie movie = Movie.decodeFile(item.file.getAbsolutePath());
                        handler.post(() -> onGifDecoded(slot, movie));
                    } else {
                        Bitmap bitmap = MediaLibrary.decodeSampled(item.file, width, height);
                        handler.post(() -> onImageDecoded(slot, bitmap));
                    }
                }, "wallpaper-decode").start();
            }
        }

        private void onGifDecoded(LayerSlot slot, Movie movie) {
            if (!visible || pending != slot || slot.released) {
                return;
            }
            if (movie == null) {
                Log.w(TAG, "Could not decode GIF " + slot.item.file);
                failPending(slot);
                return;
            }
            slot.movie = movie;
            slot.gifStart = SystemClock.uptimeMillis();
            slot.gifBitmap = Bitmap.createBitmap(movie.width(), movie.height(),
                    Bitmap.Config.ARGB_8888);
            slot.gifCanvas = new Canvas(slot.gifBitmap);
            slot.aspect = movie.width() / (float) movie.height();
            updateCrop(slot);
            drawGifFrame(slot);
            uploadGif(slot);
            slot.ready = true;
            onSlotReady(slot);
            scheduleGifTick();
        }

        private void onImageDecoded(LayerSlot slot, Bitmap bitmap) {
            if (!visible || pending != slot || slot.released) {
                if (bitmap != null) {
                    bitmap.recycle();
                }
                return;
            }
            if (bitmap == null) {
                failPending(slot);
                return;
            }
            slot.aspect = bitmap.getWidth() / (float) bitmap.getHeight();
            updateCrop(slot);
            uploadBitmap(slot, bitmap);
            bitmap.recycle();
            slot.ready = true;
            onSlotReady(slot);
        }

        @OptIn(markerClass = UnstableApi.class)
        private void startVideo(LayerSlot slot) {
            boolean audioEnabled = MediaLibrary.booleanConfig(
                    WallpaperSlideshowService.this, "audio.enabled", false);
            try {
                slot.surfaceTexture = new SurfaceTexture(slot.textureId);
                slot.surfaceTexture.setOnFrameAvailableListener(st -> {
                    slot.frameAvailable = true;
                    requestRender(0);
                }, handler);
                slot.videoSurface = new Surface(slot.surfaceTexture);
                DefaultTrackSelector trackSelector = new DefaultTrackSelector(
                        WallpaperSlideshowService.this);
                trackSelector.setParameters(trackSelector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !audioEnabled));
                DefaultRenderersFactory renderers = new DefaultRenderersFactory(
                        WallpaperSlideshowService.this)
                        .setEnableDecoderFallback(true)
                        .setMediaCodecSelector(MediaLibrary.decoderSelector(
                                WallpaperSlideshowService.this, slot.item.file,
                                MediaLibrary.useSoftwareDecoder(
                                        WallpaperSlideshowService.this, slot.item.file)));
                slot.player = new ExoPlayer.Builder(WallpaperSlideshowService.this)
                        .setRenderersFactory(renderers)
                        .setTrackSelector(trackSelector)
                        .build();
                slot.player.setVideoSurface(slot.videoSurface);
                slot.player.setRepeatMode(Player.REPEAT_MODE_ONE);
                slot.player.setVolume(audioEnabled ? 1f : 0f);
                if (audioEnabled) {
                    slot.player.setAudioAttributes(AudioAttributes.DEFAULT, true);
                }
                slot.player.addListener(new Player.Listener() {
                    @Override
                    public void onRenderedFirstFrame() {
                        if (!slot.released && !slot.ready) {
                            slot.ready = true;
                            onSlotReady(slot);
                        }
                    }

                    @Override
                    public void onVideoSizeChanged(VideoSize videoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            float ratio = videoSize.pixelWidthHeightRatio > 0f
                                    ? videoSize.pixelWidthHeightRatio : 1f;
                            slot.aspect = videoSize.width * ratio / videoSize.height;
                            updateCrop(slot);
                            requestRender(0);
                        }
                    }

                    @Override
                    public void onPlayerError(PlaybackException error) {
                        Log.w(TAG, "Video error " + slot.item.file.getName()
                                + " (" + error.getErrorCodeName() + ")");
                        if (slot == pending && !slot.ready) {
                            failPending(slot);
                        } else if (slot == current) {
                            skipCurrent();
                        }
                    }
                });
                slot.player.setMediaItem(MediaItem.fromUri(Uri.fromFile(slot.item.file)));
                slot.player.prepare();
                slot.player.play();
            } catch (RuntimeException error) {
                Log.w(TAG, "Could not prepare " + slot.item.file, error);
                failPending(slot);
            }
        }

        private void onSlotReady(LayerSlot slot) {
            if (slot != pending || slot.released || !visible) {
                releaseSlot(slot);
                return;
            }
            pending = null;
            skips = 0;
            if (current == null) {
                current = slot;
                updateCrop(current);
                requestRender(0);
                scheduleNext();
            } else {
                outgoing = current;
                current = slot;
                updateCrop(current);
                updateCrop(outgoing);
                fadeMs = MediaLibrary.fadeMs(
                        WallpaperSlideshowService.this, "wallpaper.fade.ms");
                if (fadeMs <= 0) {
                    LayerSlot old = outgoing;
                    outgoing = null;
                    releaseSlot(old);
                    fading = false;
                    requestRender(0);
                } else {
                    fading = true;
                    fadeStartMs = SystemClock.uptimeMillis();
                    requestRender(0);
                }
                scheduleNext();
            }
            if (hasGif(current) || hasGif(outgoing)) {
                scheduleGifTick();
            }
        }

        private void failPending(LayerSlot slot) {
            if (pending != slot) {
                releaseSlot(slot);
                return;
            }
            pending = null;
            releaseSlot(slot);
            bumpIndex();
            if (current == null || !visible) {
                if (++skips >= (items == null ? 1 : items.size())) {
                    skips = 0;
                    return;
                }
                startNext();
            }
        }

        private void skipCurrent() {
            LayerSlot old = current;
            current = null;
            releaseSlot(old);
            bumpIndex();
            startNext();
        }

        private void releaseLayers() {
            handler.removeCallbacks(advance);
            handler.removeCallbacks(gifTick);
            handler.removeCallbacks(renderRunnable);
            gifTickScheduled = false;
            renderScheduled = false;
            LayerSlot p = pending;
            LayerSlot c = current;
            LayerSlot o = outgoing;
            pending = null;
            current = null;
            outgoing = null;
            fading = false;
            releaseSlot(p);
            releaseSlot(c);
            releaseSlot(o);
        }

        private void releaseSlot(LayerSlot slot) {
            if (slot == null || slot.released) {
                return;
            }
            slot.released = true;
            if (slot.player != null) {
                try {
                    slot.player.release();
                } catch (RuntimeException ignored) {
                    // Already released.
                }
                slot.player = null;
            }
            if (slot.videoSurface != null) {
                slot.videoSurface.release();
                slot.videoSurface = null;
            }
            if (slot.surfaceTexture != null) {
                slot.surfaceTexture.release();
                slot.surfaceTexture = null;
            }
            if (slot.gifBitmap != null) {
                slot.gifBitmap.recycle();
                slot.gifBitmap = null;
                slot.gifCanvas = null;
                slot.movie = null;
            }
            if (glReady && slot.textureId != 0 && makeCurrent()) {
                int[] texture = {slot.textureId};
                GLES20.glDeleteTextures(1, texture, 0);
            }
            slot.textureId = 0;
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

        private void scheduleNext() {
            handler.removeCallbacks(advance);
            if (visible && surfaceReady) {
                intervalMs = MediaLibrary.slideshowIntervalMs(WallpaperSlideshowService.this);
                handler.postDelayed(advance, intervalMs);
            }
        }

        private void scheduleGifTick() {
            if (gifTickScheduled) {
                return;
            }
            if (!hasGif(current) && !hasGif(outgoing)) {
                return;
            }
            gifTickScheduled = true;
            handler.postDelayed(gifTick, GIF_FRAME_MS);
        }

        private boolean hasGif(LayerSlot slot) {
            return slot != null && slot.movie != null && !slot.released;
        }

        private void drawGifFrame(LayerSlot slot) {
            if (slot.movie == null || slot.gifCanvas == null) {
                return;
            }
            GifView.advance(slot.movie, SystemClock.uptimeMillis() - slot.gifStart);
            slot.gifCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            slot.movie.draw(slot.gifCanvas, 0f, 0f);
        }

        private void uploadGif(LayerSlot slot) {
            if (!glReady || slot.gifBitmap == null || slot.textureId == 0 || !makeCurrent()) {
                return;
            }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, slot.textureId);
            if (slot.textureUploaded) {
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, slot.gifBitmap);
            } else {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, slot.gifBitmap, 0);
                slot.textureUploaded = true;
            }
        }

        private void uploadBitmap(LayerSlot slot, Bitmap bitmap) {
            if (!makeCurrent()) {
                return;
            }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, slot.textureId);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
            slot.textureUploaded = true;
        }

        private boolean makeCurrent() {
            if (!glReady || eglDisplay == null || eglSurface == null || eglContext == null) {
                return false;
            }
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                Log.w(TAG, "eglMakeCurrent failed");
                return false;
            }
            return true;
        }

        private void requestRender(long delayMs) {
            if (renderScheduled || !glReady) {
                return;
            }
            renderScheduled = true;
            if (delayMs <= 0) {
                handler.post(renderRunnable);
            } else {
                handler.postDelayed(renderRunnable, delayMs);
            }
        }

        private void renderFrame() {
            if (!glReady || !visible || !surfaceReady || !makeCurrent()) {
                return;
            }
            for (LayerSlot slot : new LayerSlot[]{current, outgoing}) {
                if (slot != null && slot.surfaceTexture != null && slot.frameAvailable) {
                    try {
                        slot.surfaceTexture.updateTexImage();
                        slot.surfaceTexture.getTransformMatrix(slot.texMatrix);
                    } catch (RuntimeException error) {
                        Log.w(TAG, "Could not read video frame", error);
                    }
                    slot.frameAvailable = false;
                }
            }
            long now = SystemClock.uptimeMillis();
            float mix = 1f;
            if (fading && outgoing != null && current != null && fadeMs > 0) {
                mix = Math.min(1f, (now - fadeStartMs) / (float) fadeMs);
            }

            GLES20.glViewport(0, 0, width, height);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);

            if (outgoing != null && current != null) {
                drawSlot(outgoing, 1f);
                drawSlot(current, mix);
            } else if (current != null) {
                drawSlot(current, 1f);
            } else if (outgoing != null) {
                drawSlot(outgoing, 1f);
            }

            EGL14.eglSwapBuffers(eglDisplay, eglSurface);
            if (fading) {
                if (mix >= 1f) {
                    fading = false;
                    LayerSlot old = outgoing;
                    outgoing = null;
                    releaseSlot(old);
                } else {
                    requestRender(FADE_FRAME_MS);
                }
            }
        }

        private void drawSlot(LayerSlot slot, float alpha) {
            if (slot == null || slot.released || slot.textureId == 0) {
                return;
            }
            GlProgram program = slot.oes ? programOes : program2d;
            if (program == null) {
                return;
            }
            GLES20.glUseProgram(program.id);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(slot.oes ? GLES11Ext.GL_TEXTURE_EXTERNAL_OES
                    : GLES20.GL_TEXTURE_2D, slot.textureId);
            GLES20.glUniform1i(program.uTex, 0);
            GLES20.glUniform2f(program.uCrop, slot.cropU, slot.cropV);
            GLES20.glUniform1f(program.uAlpha, alpha);
            if (slot.oes && program.uTexMatrix >= 0) {
                GLES20.glUniformMatrix4fv(program.uTexMatrix, 1, false, slot.texMatrix, 0);
            }
            quad.position(0);
            GLES20.glEnableVertexAttribArray(program.aPos);
            GLES20.glVertexAttribPointer(program.aPos, 2, GLES20.GL_FLOAT,
                    false, 0, quad);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(program.aPos);
        }

        private void updateCrop(LayerSlot slot) {
            if (slot == null || width <= 0 || height <= 0 || slot.aspect <= 0f) {
                return;
            }
            float viewAspect = (float) width / height;
            if (slot.aspect > viewAspect) {
                slot.cropU = viewAspect / slot.aspect;
                slot.cropV = 1f;
            } else if (slot.aspect < viewAspect) {
                slot.cropU = 1f;
                slot.cropV = slot.aspect / viewAspect;
            } else {
                slot.cropU = 1f;
                slot.cropV = 1f;
            }
        }

        private boolean ensureGl() {
            if (glReady) {
                return true;
            }
            try {
                eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
                int[] version = new int[2];
                if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                    throw new IllegalStateException("eglInitialize");
                }
                int[] configAttribs = {
                        EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                        EGL14.EGL_RED_SIZE, 8,
                        EGL14.EGL_GREEN_SIZE, 8,
                        EGL14.EGL_BLUE_SIZE, 8,
                        EGL14.EGL_ALPHA_SIZE, 8,
                        EGL14.EGL_NONE
                };
                EGLConfig[] configs = new EGLConfig[1];
                int[] count = new int[1];
                if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0,
                        configs, 0, 1, count, 0) || count[0] == 0) {
                    throw new IllegalStateException("eglChooseConfig");
                }
                int[] contextAttribs = {
                        EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE
                };
                eglContext = EGL14.eglCreateContext(eglDisplay, configs[0],
                        EGL14.EGL_NO_CONTEXT, contextAttribs, 0);
                if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) {
                    throw new IllegalStateException("eglCreateContext");
                }
                int[] surfaceAttribs = {EGL14.EGL_NONE};
                eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0],
                        getSurfaceHolder().getSurface(), surfaceAttribs, 0);
                if (eglSurface == null || eglSurface == EGL14.EGL_NO_SURFACE) {
                    throw new IllegalStateException("eglCreateWindowSurface");
                }
                if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                    throw new IllegalStateException("eglMakeCurrent");
                }
                program2d = createProgram(false);
                programOes = createProgram(true);
                glReady = true;
                return makeCurrent();
            } catch (RuntimeException error) {
                Log.w(TAG, "Could not create EGL surface", error);
                destroyGl();
                return false;
            }
        }

        private void destroyGl() {
            glReady = false;
            if (eglDisplay != null && eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (eglSurface != null && eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface);
                }
                if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext);
                }
                EGL14.eglTerminate(eglDisplay);
            }
            eglDisplay = null;
            eglContext = null;
            eglSurface = null;
            program2d = null;
            programOes = null;
        }

        private int createTexture(boolean oes) {
            if (!makeCurrent()) {
                return 0;
            }
            int[] ids = new int[1];
            GLES20.glGenTextures(1, ids, 0);
            int target = oes ? GLES11Ext.GL_TEXTURE_EXTERNAL_OES : GLES20.GL_TEXTURE_2D;
            GLES20.glBindTexture(target, ids[0]);
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            return ids[0];
        }

        private GlProgram createProgram(boolean oes) {
            int vertex = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER);
            int fragment = compileShader(GLES20.GL_FRAGMENT_SHADER,
                    oes ? FRAGMENT_SHADER_OES : FRAGMENT_SHADER_2D);
            if (vertex == 0 || fragment == 0) {
                return null;
            }
            int id = GLES20.glCreateProgram();
            GLES20.glAttachShader(id, vertex);
            GLES20.glAttachShader(id, fragment);
            GLES20.glLinkProgram(id);
            int[] status = new int[1];
            GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, status, 0);
            GLES20.glDeleteShader(vertex);
            GLES20.glDeleteShader(fragment);
            if (status[0] == 0) {
                Log.w(TAG, "Shader link failed: " + GLES20.glGetProgramInfoLog(id));
                GLES20.glDeleteProgram(id);
                return null;
            }
            GlProgram program = new GlProgram();
            program.id = id;
            program.aPos = GLES20.glGetAttribLocation(id, "aPos");
            program.uTex = GLES20.glGetUniformLocation(id, "uTex");
            program.uCrop = GLES20.glGetUniformLocation(id, "uCrop");
            program.uAlpha = GLES20.glGetUniformLocation(id, "uAlpha");
            program.uTexMatrix = oes
                    ? GLES20.glGetUniformLocation(id, "uTexMatrix") : -1;
            return program;
        }

        private int compileShader(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
            if (status[0] == 0) {
                Log.w(TAG, "Shader compile failed: " + GLES20.glGetShaderInfoLog(shader));
                GLES20.glDeleteShader(shader);
                return 0;
            }
            return shader;
        }

        private final class LayerSlot {
            final MediaLibrary.MediaItem item;
            int textureId;
            final boolean oes;
            final float[] texMatrix = new float[16];
            float aspect = 1f;
            float cropU = 1f;
            float cropV = 1f;
            boolean ready;
            boolean released;
            boolean textureUploaded;
            boolean frameAvailable;
            Movie movie;
            Bitmap gifBitmap;
            Canvas gifCanvas;
            long gifStart;
            ExoPlayer player;
            SurfaceTexture surfaceTexture;
            Surface videoSurface;

            LayerSlot(MediaLibrary.MediaItem item, int textureId, boolean oes) {
                this.item = item;
                this.textureId = textureId;
                this.oes = oes;
            }
        }
    }

    private static final class GlProgram {
        int id;
        int aPos;
        int uTex;
        int uCrop;
        int uAlpha;
        int uTexMatrix;
    }
}
