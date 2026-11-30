package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.text.InputType;
import android.widget.*;
import java.time.LocalDate;
import java.util.Locale;
import org.json.JSONObject;

final class NatHistoryScreen {
    static boolean moving(){
        NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
        NatV36Daily.Energy sample=NatV36Daily.energy();
        return (fast!=null&&NatDailyMath.moving(fast.speed)) || (sample!=null&&NatDailyMath.moving(sample.speed));
    }
    static void show(Activity a){
        if(moving()){Toast.makeText(a,"เปิดประวัติเมื่อรถหยุด",Toast.LENGTH_SHORT).show();return;}
        LocalDate now=LocalDate.now(NatHistoryStore.BANGKOK);
        LinearLayout layout=new LinearLayout(a);layout.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(14*a.getResources().getDisplayMetrics().density);layout.setPadding(pad,pad,pad,pad);
        TextView text=new TextView(a);text.setTextSize(20);layout.addView(text);
        Button calendar=new Button(a);calendar.setText("เลือกวันที่");layout.addView(calendar);
        render(a,text,now);
        Button range=new Button(a);range.setText("ระยะทางจากพลังงานที่วัดได้");layout.addView(range);
        range.setOnClickListener(v->{if(!moving())new Thread(()->{
            String result=NatHistoryStore.get(a).measuredRange();
            a.runOnUiThread(()->{if(!a.isDestroyed()&&!a.isFinishing()&&!moving())new AlertDialog.Builder(a).setTitle("NAT Real Range").setMessage(result).setPositiveButton("ปิด",null).show();});
        }).start();});
        calendar.setOnClickListener(v->{if(!moving())new DatePickerDialog(a,(d,y,m,day)->render(a,text,LocalDate.of(y,m+1,day)),
                now.getYear(),now.getMonthValue()-1,now.getDayOfMonth()).show();});
        if (!(a instanceof ReportActivity)) {
        Button sync=new Button(a);sync.setText("ตั้งค่าการซิงก์");layout.addView(sync);
        sync.setOnClickListener(v->credentials(a,"sync_token","โทเคนซิงก์ของรถ"));
        Button restore=new Button(a);restore.setText("กู้คืนวันที่ยังไม่มีจากคลาวด์");layout.addView(restore);
        restore.setOnClickListener(v->NatCloudSync.restore(a));
        }
        ScrollView scroll=new ScrollView(a);scroll.addView(layout);
        new AlertDialog.Builder(a).setTitle("Daily History").setView(scroll).setPositiveButton("ปิด",null).show();
    }
    static void credentials(Activity a,String name,String title){
        if(moving())return;
        EditText field=new EditText(a);field.setSingleLine();field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint("กรอกโทเคนที่มีอยู่");
        new AlertDialog.Builder(a).setTitle(title).setView(field).setNegativeButton("ยกเลิก",null)
            .setNeutralButton("ปิดการเชื่อมต่อ",(d,w)->save(a,name,""))
            .setPositiveButton("บันทึก",(d,w)->{String val=field.getText().toString().trim();if(!val.isEmpty())save(a,name,val);}).show();
    }
    private static void save(Activity a,String name,String val){
        if(moving())return;
        try{NatCloudSync.configure(a,name,val);NatCloudSync.schedule(a);
            Toast.makeText(a,"บันทึกแล้ว",Toast.LENGTH_SHORT).show();}
        catch(Exception e){Toast.makeText(a,"บันทึกไม่ได้ กรุณาตรวจโทเคนและ Android Keystore",Toast.LENGTH_LONG).show();}
    }
    private static void render(Activity a,TextView text,LocalDate date){
        try{
            JSONObject o=NatHistoryStore.get(a).record(date.toString(),false);
            if(o==null){text.setText(date+"\nไม่มีข้อมูลการขับขี่ที่บันทึกไว้");return;}
            boolean energy=o.getInt("energy_pairs")>0;
            String reading=energy?String.format(Locale.US,"%.2f kWh",o.getDouble("net")):"N/A";
            String cost=energy?String.format(Locale.US,"฿%.2f",Math.max(0,o.getDouble("cost"))):"N/A";
            text.setText(String.format(Locale.US,"%s\nระยะทางที่วัดได้  %.1f กม.\nพลังงานสุทธิ  %s\nค่าไฟประมาณ  %s\nเวลาขับ  %s\nช่วงขับที่บันทึก  %d\nแบตเตอรี่  %.0f%% → %.0f%%\nค่าชาร์จจริง  N/A\n%s",
                date,o.getDouble("km"),reading,cost,NatV36Daily.duration(o.getLong("moving_ms")),o.getInt("trips"),
                o.getDouble("start_soc"),o.getDouble("end_soc"),o.getBoolean("synced")?"ซิงก์แล้ว":NatCloudSync.status(a)));
        }catch(Exception e){text.setText("อ่านประวัติไม่ได้");}
    }
}
