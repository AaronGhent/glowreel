package nz.aghent.glowreel;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

    /** Creates the clock label with its configured style, format and placement. */
    static TextView create(Context context, boolean visible) {
        String style = MediaLibrary.stringConfig(context, "clock.style", "projectivy");
        String position = MediaLibrary.stringConfig(context, "clock.position", "top_right");
        String color = MediaLibrary.stringConfig(context, "clock.color", "default");

        TextView clock = new TextView(context);
        clock.setTextSize(44f);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setIncludeFontPadding(false);

        boolean classic = "classic".equals(style);
        if (classic) {
            clock.setTextColor(colorFor(style, color));
            clock.setShadowLayer(8f, 0f, 3f, 0xCC000000);
            clock.setPadding(30, 10, 30, 10);
            GradientDrawable background = new GradientDrawable();
            background.setColor(0x59000000);
            background.setCornerRadius(18f);
            clock.setBackground(background);
        } else {
            clock.setTextColor(colorFor(style, color));
        }

        int vertical = classic ? 42 : 74;
        int horizontal = classic ? 56 : 126;
        applyPosition(clock, position, vertical, horizontal);
        clock.setVisibility(visible ? View.VISIBLE : View.GONE);
        return clock;
    }

    private static void applyPosition(TextView clock, String position, int vertical, int horizontal) {
        int gravity;
        int left = 0;
        int top = 0;
        int right = 0;
        int bottom = 0;
        switch (position) {
            case "top_left":
                gravity = Gravity.TOP | Gravity.START;
                left = horizontal;
                break;
            case "bottom_right":
                gravity = Gravity.BOTTOM | Gravity.END;
                right = horizontal;
                bottom = vertical;
                break;
            case "bottom_left":
                gravity = Gravity.BOTTOM | Gravity.START;
                left = horizontal;
                bottom = vertical;
                break;
            default:
                gravity = Gravity.TOP | Gravity.END;
                right = horizontal;
                top = vertical;
                break;
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                gravity);
        params.setMargins(left, top, right, bottom);
        clock.setLayoutParams(params);
    }

    private static int colorFor(String style, String color) {
        switch (color) {
            case "white":
                return Color.WHITE;
            case "grey":
                return 0x80FFFFFF;
            case "amber":
                return 0xFFFFC857;
            case "cyan":
                return 0xFF7FE7FF;
            default:
                return "projectivy".equals(style) ? 0x80FFFFFF : Color.WHITE;
        }
    }

    /** Time format from clock.format and clock.style: 24 or 12 hour, optional colon. */
    static SimpleDateFormat timeFormat(Context context) {
        String format = MediaLibrary.stringConfig(context, "clock.format", "24");
        String style = MediaLibrary.stringConfig(context, "clock.style", "projectivy");
        String pattern;
        if ("12".equals(format)) {
            pattern = "h:mm";
        } else if ("projectivy".equals(style)) {
            pattern = "HHmm";
        } else {
            pattern = "HH:mm";
        }
        return new SimpleDateFormat(pattern, Locale.getDefault());
    }
}
