package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Battery artwork and readable percentage occupy independent drawing layers. */
final class NatBatteryCardView extends FrameLayout {
    final TextView value;
    private final Artwork artwork;
    private Integer percent;

    NatBatteryCardView(Context context) {
        this(context, 42);
    }

    NatBatteryCardView(Context context, int maximumTextSize) {
        super(context);
        artwork = new Artwork(context);
        addView(artwork, new LayoutParams(-1, -1));
        value = new TextView(context);
        value.setGravity(Gravity.CENTER);
        value.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        value.setFontFeatureSettings("tnum");
        value.setIncludeFontPadding(false);
        value.setSingleLine(true);
        value.setAutoSizeTextTypeUniformWithConfiguration(16, maximumTextSize, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        addView(value, new LayoutParams(-1, -1));
        reading(null, 0xff94a4b3);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        if (artwork.signature) {
            value.setPadding(0, 0, 0, Math.round(height * .10f));
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        value.setPadding(Math.round(width * (artwork.bolt ? .29f : .065f)), Math.round(height * .13f),
                Math.round(width * .16f), Math.round(height * .13f));
        super.onMeasure(widthSpec, heightSpec);
    }

    void reading(Integer percent, int color) {
        this.percent = percent;
        String display = percent == null ? artwork.signature ? "—" : "N/A"
                : artwork.signature && percent < 0 ? "−" + (-percent) + "%" : percent + "%";
        if (!display.contentEquals(value.getText())) value.setText(display);
        int ink = artwork.signature && percent != null && percent >= 0
                ? NatCockpitStyle.primary(ColorScheme.nightColors(getContext())) : color;
        if (value.getCurrentTextColor() != ink) value.setTextColor(ink);
        int fill = NatChargingRescueRules.batteryFill(percent);
        if (artwork.fill != fill || artwork.color != color) {
            artwork.fill = fill;
            artwork.color = color;
            artwork.invalidate();
        }
    }

    void showSignatureReading() {
        if (artwork.signature) return;
        artwork.signature = true;
        value.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        value.setTypeface(android.graphics.Typeface.create("sans-serif-light", 0));
        requestLayout();
        artwork.invalidate();
    }

    void showApprovedBolt() {
        if (artwork.bolt) return;
        artwork.bolt = true;
        artwork.invalidate();
        requestLayout();
    }

    void mirror(NatBatteryCardView source) {
        if (source.artwork.signature) showSignatureReading();
        else if (source.artwork.bolt) showApprovedBolt();
        reading(source.percent, source.artwork.color);
    }

    String diagnostics() {
        boolean drawn = artwork.drawn && artwork.isShown() && artwork.getGlobalVisibleRect(new Rect());
        return getClass().getSimpleName() + " • " + getMeasuredWidth() + "×" + getMeasuredHeight()
                + "\nResource ID: " + artwork.frameId + " • Drawable loaded: " + (artwork.frame != null)
                + "\nFrame visible: " + drawn + " • Fill: " + artwork.fill + "%"
                + "\nText: " + value.getText() + " • Frame: #" + Integer.toHexString(artwork.color)
                + " • Text: #" + Integer.toHexString(value.getCurrentTextColor())
                + "\nRender: " + (drawn ? "Drawn (" + (artwork.frame == null ? "Canvas" : "vector") + ")" : "Not visible");
    }

    private static final class Artwork extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF interior = new RectF(8, 8, 101, 42);
        private final int frameId;
        private final Drawable frame;
        private int fill, color;
        private boolean drawn, bolt, signature;
        private final android.graphics.Path flash = new android.graphics.Path();
        {
            flash.moveTo(28, 10); flash.lineTo(16, 27); flash.lineTo(24, 27);
            flash.lineTo(21, 40); flash.lineTo(34, 22); flash.lineTo(26, 22);
            flash.close();
        }

        Artwork(Context context) {
            super(context);
            frameId = getResources().getIdentifier("nat_battery_frame", "drawable", context.getPackageName());
            Drawable loaded = null;
            if (frameId != 0) {
                try {
                    loaded = context.getDrawable(frameId);
                } catch (android.content.res.Resources.NotFoundException ignored) {
                    // Fall back to the same battery outline on Canvas.
                }
            }
            frame = loaded == null ? null : loaded.mutate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            drawn = false;
        }

        @Override protected void onDraw(Canvas canvas) {
            int width = getWidth(), height = getHeight();
            if (width < 24 || height < 20) return;
            if (signature) {
                float line = Math.max(2, getResources().getDisplayMetrics().density * 3);
                paint.setColor(NatCockpitStyle.divider(ColorScheme.nightColors(getContext())));
                canvas.drawRect(0, height-line, width, height, paint);
                paint.setColor(color);
                canvas.drawRect(0, height-line, width * fill / 100f, height, paint);
                drawn = true;
                return;
            }
            int checkpoint = canvas.save();
            canvas.scale(width / 120f, height / 50f);
            if (fill > 0) {
                int clip = canvas.save();
                canvas.clipRect(interior.left, interior.top,
                        interior.left + interior.width() * fill / 100f, interior.bottom);
                paint.setColor(color);
                paint.setAlpha(68);
                canvas.drawRoundRect(interior, 5, 5, paint);
                canvas.restoreToCount(clip);
            }
            if (frame != null) {
                frame.setTint(color);
                frame.setBounds(0, 0, 120, 50);
                frame.draw(canvas);
            } else {
                paint.setColor(color);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3.2f);
                canvas.drawRoundRect(4, 4, 105, 46, 9, 9, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(109, 15, 118, 35, 3, 3, paint);
            }
            if (bolt) {
                paint.setColor(color);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(flash, paint);
            }
            canvas.restoreToCount(checkpoint);
            drawn = true;
        }
    }
}
