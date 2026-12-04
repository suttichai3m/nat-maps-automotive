package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Read-only cockpit visualization. No ADAS write operations or inferred surrounding objects. */
final class NatBydControl extends LinearLayout {
    private final TextView operational,assist;
    private final DrivingView driving;
    NatBydControl(Activity a,boolean dark){
        super(a);setOrientation(VERTICAL);
        int dp=NatCockpitStyle.dp(a,12);setPadding(dp,0,dp,dp);
        ScrollView scroll=new ScrollView(a);addView(scroll,new LayoutParams(-1,0,1));
        LinearLayout content=new LinearLayout(a);content.setOrientation(VERTICAL);scroll.addView(content);
        driving=new DrivingView(a,dark);content.addView(driving,new LayoutParams(-1,NatCockpitStyle.dp(a,186)));
        operational=text(a,dark,15);content.addView(operational);
        assist=text(a,dark,13);
        assist.setText("Driving & lane assistance · ไม่พบข้อมูลที่ยืนยัน\nCollision assistance · ไม่พบข้อมูลที่ยืนยัน\nBlind spot / parking sensors · ไม่พบข้อมูลที่ยืนยัน\nComfort controls · อ่านสถานะที่รองรับเท่านั้น");
        content.addView(assist);
    }
    private static TextView text(Context a,boolean dark,int size){
        TextView v=new TextView(a);v.setTextColor(NatCockpitStyle.primary(dark));v.setTextSize(size);
        v.setGravity(Gravity.START);v.setLineSpacing(NatCockpitStyle.dp(a,7),1);return v;
    }
    void refresh(){
        NatVehicleData.Reading ready=NatVehicleData.get("Vehicle READY");
        String gear=NatReadOnlyVehicle.freshGear();
        String next="Gear "+gear+"  ·  "+(ready==null?"READY ไม่ทราบ":ready.display())
                +"\nOEM 12V · "+NatReadOnlyVehicle.voltageLevel()
                +"\nทิศทางบนภาพจากแผนนำทาง";
        if(!next.contentEquals(operational.getText()))operational.setText(next);
        driving.maneuver(NatNativeGuidance.fresh());
    }
    private static final class DrivingView extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean dark;
        private Drawable arrow;
        private String key="";
        DrivingView(Context context,boolean dark){super(context);this.dark=dark;setContentDescription("BYD Seal · ทิศทางตามแผนนำทาง");}
        void maneuver(NatNativeGuidance.Snapshot snapshot){
            NatNativeGuidance.Maneuver turn=snapshot==null?null:snapshot.current;
            String next=turn==null?"":turn.type+"|"+turn.side;
            if(next.equals(key))return;
            key=next;arrow=turn==null?null:new NatNavigationArrow(turn,dark,true);invalidate();
        }
        @Override protected void onDraw(Canvas canvas){
            int saved=canvas.save();
            float scale=Math.min(getWidth()/160f,getHeight()/180f);
            canvas.translate((getWidth()-160*scale)/2f,0);canvas.scale(scale,scale);
            if(arrow!=null){arrow.setBounds(53,6,107,60);arrow.draw(canvas);}
            paint.setColor(dark?0xff64acdb:0xff246795);
            canvas.drawRoundRect(new RectF(49,67,111,168),19,19,paint);
            paint.setColor(dark?0xff192f47:0xffdeebf5);
            canvas.drawRoundRect(new RectF(59,89,101,112),10,10,paint);
            canvas.drawRoundRect(new RectF(60,125,100,144),9,9,paint);
            paint.setColor(0xffd9f3ff);canvas.drawRoundRect(new RectF(52,75,64,79),2,2,paint);
            canvas.drawRoundRect(new RectF(96,75,108,79),2,2,paint);
            canvas.restoreToCount(saved);
        }
    }
}
