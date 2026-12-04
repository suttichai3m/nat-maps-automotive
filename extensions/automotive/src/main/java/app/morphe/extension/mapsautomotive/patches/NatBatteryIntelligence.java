package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.JSONArray;
import org.json.JSONObject;

/** Existing System Diagnostics can open this page without acquiring its own sensors. */
final class NatBatteryIntelligence {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final long CAPTURE_INTERVAL_MS=2000;
    private static final int CAPTURE_LIMIT=15;
    private NatBatteryIntelligence() {}

    static void show(Activity host) {
        if(host==null||host.isDestroyed()||host.isFinishing()||NatHistoryScreen.moving())return;
        boolean dark=ColorScheme.nightColors(host);
        Context ui=NatCockpitStyle.dialogContext(host);
        LinearLayout content=new LinearLayout(ui);content.setOrientation(LinearLayout.VERTICAL);
        int pad=NatCockpitStyle.dp(ui,16);content.setPadding(pad,pad,pad,pad);
        TextView status=new TextView(ui);status.setTextSize(16);status.setFontFeatureSettings("tnum");
        content.addView(status);
        Button export=new Button(ui);export.setText("ส่งออก JSON, CSV และรายงาน");
        NatCockpitStyle.action(export,dark,false);content.addView(export);
        export.setOnClickListener(v->export(host));
        Button capture=new Button(ui);capture.setText("บันทึกสัญญาณ 30 วินาที");
        NatCockpitStyle.action(capture,dark,false);content.addView(capture);
        ScrollView scroll=new ScrollView(ui);scroll.addView(content);
        AlertDialog dialog=NatCockpitStyle.dialog(host).setTitle("NAT Battery Intelligence")
                .setView(scroll).setPositiveButton("ปิด",null).create();
        Runnable refresh=new Runnable(){
            @Override public void run(){
                if(!dialog.isShowing()||host.isDestroyed())return;
                if(NatHistoryScreen.moving()){dialog.dismiss();return;}
                try {
                    String text=describe(NatVehicleData.report())+"\n\nประวัติสถานะเตือน 12V\n"
                            +NatHistoryStore.get(host).voltageStatusHistory(System.currentTimeMillis()-86_400_000L);
                    if(!text.contentEquals(status.getText()))status.setText(text);
                } catch(Exception failure){status.setText("Diagnostic snapshot unavailable");}
                if(!NatBatteryGuardian.telemetryPaused())MAIN.postDelayed(this,3000);
            }
        };
        AlertDialog dialogRef=dialog;
        Runnable session=new Runnable(){
            JSONArray frames;
            long started;
            @Override public void run(){
                if(!dialogRef.isShowing())return;
                if(frames==null){frames=new JSONArray();started=android.os.SystemClock.elapsedRealtime();}
                boolean paused=NatBatteryGuardian.optionalPaused()||NatHistoryScreen.moving()
                        ||dialogRef.getWindow()==null||!dialogRef.getWindow().getDecorView().hasWindowFocus();
                long age=android.os.SystemClock.elapsedRealtime()-started;
                if(!paused&&frames.length()<CAPTURE_LIMIT&&age<CAPTURE_INTERVAL_MS*CAPTURE_LIMIT){
                    try{
                        JSONObject frame=NatVehicleData.report();
                        frame.put("engine_power",NatDrivePower.diagnostics());
                        frames.put(frame);
                    }catch(Exception failure){finish("capture error");return;}
                    capture.setText("กำลังบันทึก "+frames.length()+"/"+CAPTURE_LIMIT);
                    // Run only while this dialog is in the foreground. Read the existing cache.
                    MAIN.postDelayed(this,CAPTURE_INTERVAL_MS);
                    return;
                }
                finish(paused?"paused":"complete");
            }
            private void finish(String status){
                JSONArray result=frames;frames=null;
                capture.setText("บันทึกสัญญาณ 30 วินาที");capture.setEnabled(true);
                if(result.length()==0)return;
                Context app=host.getApplicationContext();
                IO.execute(()->{
                    try{
                        JSONObject report=new JSONObject().put("schema","nat_signature_signal_capture_v1")
                                .put("completion",status).put("samples",result);
                        write(app,"NAT-signal-session-"+System.currentTimeMillis()+".json","application/json",report.toString(2));
                        MAIN.post(()->Toast.makeText(app,"บันทึก Signal Capture ใน Downloads แล้ว",Toast.LENGTH_LONG).show());
                    }catch(Exception failure){MAIN.post(()->Toast.makeText(app,"ส่งออก Signal Capture ไม่สำเร็จ",Toast.LENGTH_LONG).show());}
                });
            }
        };
        capture.setOnClickListener(v->{capture.setEnabled(false);session.run();});
        dialog.setOnDismissListener(ignored->{MAIN.removeCallbacks(refresh);MAIN.removeCallbacks(session);});
        dialog.show();refresh.run();
    }

    static void showVoltage(Activity host) {
        if(host.isFinishing()||host.isDestroyed())return;
        NatCockpitStyle.dialog(host).setTitle("12V Battery Voltage")
                .setMessage(NatVehicleData.voltage()+"\n"+NatVehicleData.voltageCaption()
                        +"\nOEM warning: "+NatReadOnlyVehicle.voltageLevel())
                .setNeutralButton("Diagnostics",(dialog,which)->MAIN.postDelayed(()->show(host),200))
                .setPositiveButton("ปิด",null).show();
    }

    private static String describe(JSONObject snapshot) {
        StringBuilder text=new StringBuilder("Guardian · ").append(snapshot.optString("guardian"));
        JSONArray rows=snapshot.optJSONArray("signals");
        if(rows==null)return text.toString();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            text.append("\n\n").append(row.optString("property")).append(" · ").append(row.optString("display"))
                .append("\n").append(row.optString("source")).append(" · ").append(row.optString("status"));
            long last=row.optLong("last_success_ms",-1);
            if(last>=0)text.append(" · ").append(new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT)
                    .format(new java.util.Date(last)));
        }
        return text.toString();
    }

    private static void export(Activity host){
        Context app=host.getApplicationContext();
        IO.execute(()->{
            try{
                JSONObject report=NatVehicleData.report();
                report.put("voltage_history_kind","OEM warning state, no numeric 12V history");
                report.put("voltage_history",NatHistoryStore.get(app).voltageStatusHistory(System.currentTimeMillis()-86_400_000L));
                String stem="NAT-battery-"+System.currentTimeMillis();
                write(app,stem+".json","application/json",report.toString(2));
                write(app,stem+".csv","text/csv",csv(report.getJSONArray("signals")));
                write(app,stem+".txt","text/plain",describe(report)+"\n\n"+report.optString("voltage_history"));
                MAIN.post(()->Toast.makeText(host,"บันทึกใน Downloads แล้ว",Toast.LENGTH_LONG).show());
            }catch(Exception failure){
                MAIN.post(()->Toast.makeText(host,"ส่งออก Diagnostics ไม่สำเร็จ",Toast.LENGTH_LONG).show());
            }
        });
    }

    private static String csv(JSONArray signals){
        String[] fields={"property","property_id","raw","converted","unit","source","permission","timestamp_ms","last_success_ms","status"};
        StringBuilder out=new StringBuilder(String.join(",",fields)).append("\r\n");
        for(int i=0;i<signals.length();i++){
            JSONObject row=signals.optJSONObject(i);
            for(int j=0;j<fields.length;j++){
                if(j>0)out.append(',');
                String value=row.isNull(fields[j])?"":row.optString(fields[j],"");
                // Prevent spreadsheet formula interpretation of text supplied by read diagnostics.
                if(!value.isEmpty()&&"=+-@".indexOf(value.charAt(0))>=0&&!value.matches("-?[0-9]+(\\.[0-9]+)?"))value="'"+value;
                String quote=Character.toString((char)34);
                out.append(quote).append(value.replace(quote,quote+quote)).append(quote);
            }
            out.append("\r\n");
        }
        return out.toString();
    }

    private static void write(Context app,String name,String type,String body)throws IOException {
        ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        values.put(MediaStore.MediaColumns.MIME_TYPE,type);values.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri uri=app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException("Downloads unavailable");
        boolean success=false;
        try{
            try(OutputStream stream=app.getContentResolver().openOutputStream(uri)){
                if(stream==null)throw new IOException("No stream");
                stream.write(body.getBytes(StandardCharsets.UTF_8));
            }
            values.clear();values.put(MediaStore.MediaColumns.IS_PENDING,0);
            success=app.getContentResolver().update(uri,values,null,null)==1;
            if(!success)throw new IOException("Publish failed");
        }finally{if(!success)app.getContentResolver().delete(uri,null,null);}
    }
}
