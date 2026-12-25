package nz.aghent.glowreel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Movie;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/**
 * Draws an animated GIF {@link Movie}, center-cropped to fill the view.
 * Shared by the screensaver and the viewer.
 */
@SuppressWarnings("deprecation")
public final class GifView extends View {

    private static final Paint PAINT = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private static final int FRAME_MS = 33;

    private Movie movie;
    private long start;
    private boolean fitTall;

    public GifView(Context context) {
        super(context);
    }

    public void setMovie(Movie movie) {
        this.movie = movie;
        this.start = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Fits tall GIFs on TV screens instead of center-cropping them. */
    public void setFitTall(boolean fitTall) {
        this.fitTall = fitTall;
    }

    public void clear() {
        movie = null;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (movie == null) {
            return;
        }
        advance(movie, SystemClock.uptimeMillis() - start);
        drawCentered(canvas, movie, getWidth(), getHeight(), fitTall);
        // Keep animating until the movie is cleared.
        postInvalidateDelayed(FRAME_MS);
    }

    /** Sets the movie to the frame that corresponds to {@code elapsedMs}, looping. */
    public static void advance(Movie movie, long elapsedMs) {
        int duration = Math.max(1, movie.duration());
        movie.setTime((int) (elapsedMs % duration));
    }

    /** Draws the current frame of {@code movie} centered and scaled to cover the area. */
    public static void drawCentered(Canvas canvas, Movie movie, int areaWidth, int areaHeight) {
        drawCentered(canvas, movie, areaWidth, areaHeight, false);
    }

    public static void drawCentered(Canvas canvas, Movie movie, int areaWidth, int areaHeight,
                                   boolean fitTall) {
        int movieWidth = Math.max(1, movie.width());
        int movieHeight = Math.max(1, movie.height());
        boolean fit = fitTall && movieHeight > movieWidth;
        float scale = fit
                ? Math.min((float) areaWidth / movieWidth, (float) areaHeight / movieHeight)
                : Math.max((float) areaWidth / movieWidth, (float) areaHeight / movieHeight);
        float drawWidth = movieWidth * scale;
        float drawHeight = movieHeight * scale;
        canvas.save();
        canvas.translate((areaWidth - drawWidth) / 2f, (areaHeight - drawHeight) / 2f);
        canvas.scale(scale, scale);
        movie.draw(canvas, 0f, 0f, PAINT);
        canvas.restore();
    }
}
