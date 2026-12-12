package nz.aghent.glowreel;

import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows one media layer at a time with a crossfade.
 *
 * The next layer is added on top of the current one, starts almost transparent
 * and fades in once it is ready. The layers underneath stay visible during the
 * fade and are removed when the fade finishes, so every change blends with the
 * item before it. A duration of 0 switches instantly.
 */
final class Crossfade {

    /**
     * Alpha of a layer that is added but not yet visible. Views at exactly 0 are
     * skipped when drawing, and a TextureView must draw to receive video frames.
     */
    private static final float PARKED_ALPHA = 0.001f;

    /** One piece of content on the stage, such as an image, a GIF or a video. */
    interface Layer {
        View view();

        /**
         * Prepares the content. Calls {@code ready} on the main thread once it can
         * be shown, or {@code failed} if it cannot be played.
         */
        void start(Runnable ready, Runnable failed);

        /** How long the layer stays on screen once shown, in milliseconds. */
        long holdMs();

        /** Frees the content. The view has already been removed from the stage. */
        void release();
    }

    /** Called when a layer starts fading in, so the caller can start its timer. */
    interface Listener {
        void onShown(Layer layer);
    }

    private final FrameLayout stage;
    private final int fadeMs;
    private final Listener listener;
    private final List<Layer> shown = new ArrayList<>();
    private Layer pending;
    private Layer current;

    Crossfade(FrameLayout stage, int fadeMs, Listener listener) {
        this.stage = stage;
        this.fadeMs = Math.max(0, fadeMs);
        this.listener = listener;
    }

    /**
     * Replaces the content with {@code next} once it is ready. A newer call cancels
     * a layer that is still loading. {@code failed} runs if {@code next} cannot play.
     */
    void show(Layer next, Runnable failed) {
        cancelPending();
        pending = next;
        View view = next.view();
        view.setAlpha(fadeMs > 0 ? PARKED_ALPHA : 1f);
        stage.addView(view);
        next.start(() -> {
            if (pending == next) {
                pending = null;
                promote(next);
            }
        }, () -> {
            if (pending == next) {
                pending = null;
                discard(next);
            }
            if (failed != null) {
                failed.run();
            }
        });
    }

    /** Removes and releases every layer, including one that is still loading. */
    void releaseAll() {
        cancelPending();
        for (Layer layer : new ArrayList<>(shown)) {
            discard(layer);
        }
        shown.clear();
        current = null;
    }

    private void promote(Layer next) {
        current = next;
        shown.add(next);
        listener.onShown(next);
        View view = next.view();
        if (fadeMs <= 0) {
            view.setAlpha(1f);
            retireExcept(next);
            return;
        }
        view.animate().alpha(1f).setDuration(fadeMs).withEndAction(() -> {
            // A newer layer may have taken over while this one was fading in.
            if (current == next) {
                retireExcept(next);
            }
        }).start();
    }

    private void retireExcept(Layer keep) {
        for (Layer layer : new ArrayList<>(shown)) {
            if (layer != keep) {
                discard(layer);
            }
        }
    }

    private void cancelPending() {
        if (pending != null) {
            Layer loading = pending;
            pending = null;
            discard(loading);
        }
    }

    private void discard(Layer layer) {
        shown.remove(layer);
        if (current == layer) {
            current = null;
        }
        View view = layer.view();
        view.animate().cancel();
        stage.removeView(view);
        layer.release();
    }
}
