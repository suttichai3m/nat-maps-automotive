package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.widget.TextView;
import java.util.Objects;

/** Draws the battery behind the same accessible percentage used by Large Display. */
final class NatBatteryGauge extends TextView {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Integer percent;
    private boolean held;
    private int gaugeColor;
    private final Drawable frame;

    NatBatteryGauge(Context context) {
        super(context);
        int frameId = getResources().getIdentifier("nat_battery_frame","drawable",context.getPackageName());
        frame = frameId==0?null:context.getDrawable(frameId).mutate();
        int terminalInset=Math.round(12*getResources().getDisplayMetrics().density);
        setPadding(0,0,terminalInset,0);

    }

    void reading(Integer value, int color, boolean isHeld, int ink) {
        boolean changed = !Objects.equals(percent, value) || held != isHeld || gaugeColor != color;
        gaugeColor = color;
        percent = value;
        held = isHeld;
        String display = value == null ? "N/A" : value + "%";
        if (!display.contentEquals(getText())) setText(display);
        setContentDescription(display + (held ? " ข้อมูลล่าสุดที่มี" : ""));
        if (getCurrentTextColor() != ink) setTextColor(ink);
        else if (changed) invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w=getWidth(), h=getHeight();
        if(w>20&&h>16){
            float left=w*(8f/120), right=w*(101f/120);
            float top=h*(8f/50), bottom=h*(42f/50);
            if(percent!=null&&percent>0){
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(gaugeColor);paint.setAlpha(held?70:100);
                float fill=(right-left)*NatChargingRescueRules.batteryFill(percent)/100f;
                canvas.drawRoundRect(left,top,left+fill,bottom,3,3,paint);
            }
            if(frame!=null){
                frame.setBounds(0,0,w,h);
                frame.setTint(gaugeColor);
                frame.draw(canvas);
            }else{
                paint.setColor(gaugeColor);paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(2,h*.06f));
                canvas.drawRoundRect(w*.033f,h*.08f,w*.875f,h*.92f,h*.15f,h*.15f,paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(w*.91f,h*.3f,w*.982f,h*.7f,3,3,paint);
            }
        }
        super.onDraw(canvas);
    }
}
