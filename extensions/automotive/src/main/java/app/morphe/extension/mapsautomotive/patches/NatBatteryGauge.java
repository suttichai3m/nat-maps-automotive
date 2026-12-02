package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.TextView;
import java.util.Objects;

/** Draws the battery behind the same accessible percentage used by Large Display. */
final class NatBatteryGauge extends TextView {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Integer percent;

    NatBatteryGauge(Context context) {
        super(context);
    }

    void reading(Integer value, int color) {
        boolean changed = !Objects.equals(percent, value);
        percent = value;
        if (getCurrentTextColor() != color) setTextColor(color);
        else if (changed) invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float dp = getResources().getDisplayMetrics().density;
        float left = 5 * dp, top = 3 * dp, right = getWidth() - 10 * dp;
        float bottom = getHeight() - 3 * dp;
        if (right > left + 4 * dp && bottom > top) {
            int color = getCurrentTextColor();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            float third = (bottom - top) / 3;
            canvas.drawRoundRect(right, top + third, right + 4 * dp, bottom - third, dp, dp, paint);
            if (percent != null && percent > 0) {
                float width = (right - left - 4 * dp) * Math.min(percent, 100) / 100f;
                paint.setAlpha(42);
                canvas.drawRoundRect(left + 2 * dp, top + 2 * dp, left + 2 * dp + width,
                        bottom - 2 * dp, 3 * dp, 3 * dp, paint);
            }
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * dp);
            canvas.drawRoundRect(left, top, right, bottom, 6 * dp, 6 * dp, paint);
        }
        super.onDraw(canvas);
    }
}
