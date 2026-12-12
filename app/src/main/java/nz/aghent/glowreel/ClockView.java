package nz.aghent.glowreel;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Locale;

/** The digital clock shown in the top-right corner of the screensaver and viewer. */
final class ClockView {

    private ClockView() {
    }

    /** Creates the clock label with its style and top-right placement. */
    static TextView create(Context context, boolean visible) {
        TextView clock = new TextView(context);
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(44f);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setShadowLayer(8f, 0f, 3f, 0xCC000000);
        clock.setPadding(30, 10, 30, 10);
        clock.setIncludeFontPadding(false);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0x59000000);
        background.setCornerRadius(18f);
        clock.setBackground(background);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        params.setMargins(0, 42, 56, 0);
        clock.setLayoutParams(params);
        clock.setVisibility(visible ? View.VISIBLE : View.GONE);
        return clock;
    }

    /** Time format that follows the system 12 or 24 hour setting. */
    static SimpleDateFormat timeFormat(Context context) {
        String pattern = DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm";
        return new SimpleDateFormat(pattern, Locale.getDefault());
    }
}
