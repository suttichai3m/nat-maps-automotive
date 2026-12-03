package app.morphe.extension.mapsautomotive.patches;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.provider.MediaStore;
import android.widget.*;
import org.json.*;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Explicit local diagnostic capture from existing read-only caches. No GPS coordinates or network upload. */
final class NatSignalRecorder {
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"nat-signal-export");t.setDaemon(true);return t;});
 private static final ArrayList<String> rows=new ArrayList<>();
 private static final int MAX_ROW_CHARS=16000;
 private static long started=-1,wall,last=-1,ended=-1;private static int rejected;
 private static long persistedStart=-1,persistedEnd=-1;
 private static boolean recording,writing;private static String reason="not started",saved="not saved";
 private static Context app;private static Batch pending;
 private static final class Batch{
  final Context context;final ArrayList<String> data;final long start,wall,end;final int dropped;final boolean active;final String reason;
  Batch(Context c){context=c;data=new ArrayList<>(rows);start=started;wall=NatSignalRecorder.wall;end=ended;dropped=rejected;active=recording;reason=NatSignalRecorder.reason;}
 }
 static synchronized boolean running(){
  if(recording&&(!BydBatteryPatch.isActive()||!NatSignalRules.within(SystemClock.elapsedRealtime(),started,rows.size()))){finish("limit or vehicle service inactive");}
  return recording;
 }
 static synchronized JSONObject state()throws JSONException{
  return new JSONObject().put("running",recording).put("rows",rows.size()).put("dropped",rejected).put("reason",reason).put("checkpoint",saved);
 }
 private static File file(Context c){File dir=c.getExternalFilesDir("nat_signal");if(dir==null)dir=new File(c.getFilesDir(),"nat_signal");return new File(dir,"NAT-V4.0-vehicle-signal-last.json");}
 private static synchronized boolean start(Activity a){
  if(NatBatteryGuardian.optionalPaused())return false;
  if(recording||writing||!BydBatteryPatch.isActive()||!SafeMode.on(a,SafeMode.BYD_BATTERY))return false;
  NatV33Telemetry.Fast f=NatV33Telemetry.fast();long now=SystemClock.elapsedRealtime();
  if(f==null||!NatSignalRules.parked(f.speed,now,f.at))return false;
  app=a.getApplicationContext();rows.clear();rejected=0;started=now;wall=System.currentTimeMillis();last=-1;ended=-1;recording=true;reason="recording";saved="checkpoint pending";checkpoint();return true;
 }
 static void pauseForPower(){finish("Battery Guardian");}
 private static synchronized void finish(String why){
  if(!recording)return;recording=false;ended=SystemClock.elapsedRealtime();reason=why;checkpoint();
 }
 private static Object num(double n){return Double.isFinite(n)?n:JSONObject.NULL;}
 private static JSONObject signal(String source,String unit,double value,long now,long at,double min,double max,long maxAge)throws JSONException{
  boolean valid=NatSignalRules.bounded(value,min,max)&&NatSignalRules.fresh(now,at,maxAge);
  return new JSONObject().put("source",source).put("unit",unit).put("value",valid?value:JSONObject.NULL).put("age_ms",at>=0&&now>=at?now-at:JSONObject.NULL).put("status",valid?"CANDIDATE_COMPARE_CLUSTER":at<0?"NO_SAMPLE":!NatSignalRules.fresh(now,at,maxAge)?"STALE":"INVALID_OR_UNAVAILABLE");
 }
 private static JSONObject sample(Context c,long now)throws JSONException{
  JSONObject o=new JSONObject().put("wall_ms",System.currentTimeMillis()).put("elapsed_ms",now);
  NatV33Telemetry.Fast f=NatV33Telemetry.fast();NatV33Telemetry.Slow s=NatV33Telemetry.slow();NatV36Daily.Energy e=NatV36Daily.energy();
  o.put("soc",signal("BYD statistic","%",f==null?Double.NaN:f.soc,now,f==null?-1:f.at,0,100,1800));
  o.put("speed",signal("BYD statistic","km/h",f==null?Double.NaN:f.speed,now,f==null?-1:f.at,0,250,1800));
  o.put("odo",signal("BYD statistic","km",s==null?Double.NaN:s.odo,now,s==null?-1:s.at,0,2000000,15000));
  o.put("bms_energy",signal("BYD energy reader","kWh",e==null?Double.NaN:e.kwh,now,e==null?-1:e.at,0,150,15000));
  o.put("estimated_range_km",num(s==null?Double.NaN:s.range)).put("sdk_range_km",num(NatFieldTelemetry.range()));
  o.put("bms_average_kw_not_motor",num(s==null?Double.NaN:s.kw));
  o.put("sdk",BydBatteryPatch.diagnosticSnapshot());
  JSONObject health=BydBatteryPatch.natHealthSnapshot();o.put("health_raw",health==null?JSONObject.NULL:health);
  NatVehicleExtras.Values x=NatVehicleExtras.read();if(x!=null)o.put("display_tpms_front",x.front).put("display_tpms_rear",x.rear).put("ac_driver",x.driver).put("ac_passenger",x.passenger);
  NatReadOnlyVehicle.Values v=NatReadOnlyVehicle.read();if(v!=null)o.put("gear",v.gear).put("doors_front",v.front).put("doors_rear",v.rear).put("aux_battery_level_not_volts",v.lowVoltage);
  NatPrediction.Snapshot p=NatPrediction.freshSnapshot();if(p!=null)o.put("forecast_not_route_ui_verified",new JSONObject().put("age_ms",Math.max(0,now-p.at)).put("arrival_percent",p.google).put("distance_km",num(p.km)).put("remaining_kwh",num(p.remainingKwh)).put("charging_stops",p.charges));
  NatV33Telemetry.Today today=NatV33Telemetry.today();if(today!=null)o.put("daily_observed",new JSONObject().put("km",num(today.km)).put("net_kwh",num(today.observedNet)).put("covered_km",num(today.observedKm)).put("pairs",today.detailPairs));
  return o;
 }
 // Called on existing BYD worker after fast SDK read; never calls new vehicle methods.
 static synchronized void capture(Context c){
  long now=SystemClock.elapsedRealtime();if(!running()||c==null||!NatSignalRules.due(now,last))return;
  long gap=last<0?0:now-last;last=now;
  try{
   String line=sample(c,now).put("gap_since_previous_ms",gap).toString();
   if(line.length()<=MAX_ROW_CHARS)rows.add(line);else rejected++;
  }catch(Exception ex){rejected++;}
  if(rows.size()%20==0)checkpoint();
  if(!NatSignalRules.within(now,started,rows.size()))finish("30 minute / sample limit");
 }
 private static synchronized void checkpoint(){
  if(app==null||started<0)return;
  pending=new Batch(app);
  if(writing)return;
  writing=true;IO.execute(NatSignalRecorder::drain);
 }
 private static void drain(){
  while(true){
   Batch b;synchronized(NatSignalRecorder.class){b=pending;pending=null;if(b==null){writing=false;return;}}
   String result;
   try{
    File target=file(b.context),dir=target.getParentFile();if(dir==null||!dir.exists()&&!dir.mkdirs())throw new java.io.IOException("directory");
    AtomicFile atomic=new AtomicFile(target);FileOutputStream stream=null;
    try{
     stream=atomic.startWrite();JSONObject header=new JSONObject().put("schema","nat_vehicle_signal_v1").put("start_wall_ms",b.wall).put("start_elapsed_ms",b.start).put("end_elapsed_ms",b.end).put("recording_at_checkpoint",b.active).put("reason",b.reason).put("dropped",b.dropped).put("cluster_validation","NOT_TESTED").put("row_count",b.data.size());
     String h=header.toString();stream.write((h.substring(0,h.length()-1)+",\"samples\":[").getBytes(StandardCharsets.UTF_8));
     for(int i=0;i<b.data.size();i++){if(i>0)stream.write(',');stream.write(b.data.get(i).getBytes(StandardCharsets.UTF_8));}
     stream.write("]}".getBytes(StandardCharsets.UTF_8));atomic.finishWrite(stream);stream=null;
    }catch(Exception e){if(stream!=null)atomic.failWrite(stream);throw e;}
    synchronized(NatSignalRecorder.class){persistedStart=b.start;persistedEnd=b.end;}
    result="saved "+b.data.size()+" samples: "+target.getAbsolutePath();
   }catch(Exception e){result="checkpoint failed: "+e.getClass().getSimpleName();}
   synchronized(NatSignalRecorder.class){saved=result;}
  }
 }
 private static void exportDownloads(Activity host){
  if(Build.VERSION.SDK_INT<29)return;
  Context context=host.getApplicationContext();
  final long expectedStart,expectedEnd;
  synchronized(NatSignalRecorder.class){
   finish("user exported");
   expectedStart=started;
   expectedEnd=ended;
  }
  // The final checkpoint and this copy run in order on the same executor.
  IO.execute(()->{
   Uri destination=null;
   String message;
   try{
    synchronized(NatSignalRecorder.class){
     if(expectedStart>=0&&(persistedStart!=expectedStart||persistedEnd!=expectedEnd))throw new IOException("checkpoint unavailable");
    }
    try(InputStream input=new AtomicFile(file(context)).openRead()){
     ContentValues values=new ContentValues();
     values.put(MediaStore.MediaColumns.DISPLAY_NAME,"NAT-vehicle-signal-"+System.currentTimeMillis()+".json");
     values.put(MediaStore.MediaColumns.MIME_TYPE,"application/json");
     values.put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/NAT Maps");
     values.put(MediaStore.MediaColumns.IS_PENDING,1);
     destination=context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
     if(destination==null)throw new IOException("Downloads unavailable");
     try(OutputStream output=context.getContentResolver().openOutputStream(destination,"w")){
      if(output==null)throw new IOException("Downloads stream unavailable");
      byte[] buffer=new byte[8192];
      int count;
      while((count=input.read(buffer))!=-1)output.write(buffer,0,count);
     }
     values.clear();
     values.put(MediaStore.MediaColumns.IS_PENDING,0);
     if(context.getContentResolver().update(destination,values,null,null)!=1)throw new IOException("Downloads publish failed");
     message="บันทึก JSON แล้วใน Downloads / NAT Maps";
    }
   }catch(Exception error){
    if(destination!=null){
     try{context.getContentResolver().delete(destination,null,null);}catch(RuntimeException ignored){}
    }
    ReportLog.w("NatSignalRecorder","Downloads export failed",error);
    message="ส่งออกไม่ได้ • ตรวจว่าเคยบันทึกสำเร็จ และมีพื้นที่ว่างใน Downloads";
   }
   final String result=message;
   MAIN.post(()->Toast.makeText(context,result,Toast.LENGTH_LONG).show());
  });
 }
 private static TextView label(Activity a,LinearLayout l,String text){TextView t=new TextView(a);t.setText(text);t.setTextSize(15);t.setPadding(8,8,8,8);l.addView(t);return t;}
 private static void button(Activity a,LinearLayout l,String text,Runnable r){Button b=new Button(a);b.setText(text);b.setAllCaps(false);l.addView(b);b.setOnClickListener(v->r.run());}
 private static synchronized String statusText(Context c){
  running();NatV33Telemetry.Fast f=NatV33Telemetry.fast();
  return (recording?"กำลังบันทึก":"ไม่ได้บันทึก")+" • "+rows.size()+" ตัวอย่าง • "+rejected+" ข้าม\n"+reason+"\n"+saved+"\nSpeed: "+(f==null?"—":f.speed)+" km/h\n\n"+NatDrivePower.summary()+"\n\n"+NatVehicleExtras.tyreDiagnostics()+"\n\nไฟล์ล่าสุด: "+file(c).getAbsolutePath()+"\nสถานะบนรถจริง: NOT TESTED จนกว่าจะเทียบหน้าปัด";
 }
 static void show(Activity a){
  if(a==null||a.isFinishing()||a.isDestroyed()||!SafeMode.on(a,SafeMode.BYD_BATTERY))return;
  LinearLayout l=new LinearLayout(a);l.setOrientation(1);ScrollView sc=new ScrollView(a);sc.addView(l);
  label(a,l,"จอดรถก่อนกดเริ่ม • บันทึก 30 นาทีสูงสุด จากนั้นปิดหน้านี้แล้วขับตามปกติ • เก็บเฉพาะข้อมูลรถ ไม่เก็บพิกัดหรือบัญชีผู้โดยสาร • ไม่ส่งข้อมูลออนไลน์");
  TextView report=label(a,l,"กำลังตรวจข้อมูล");
  button(a,l,"Start 30 min recording",()->NatCockpitStyle.dialog(a).setTitle("เริ่มบันทึกและแทนที่ไฟล์ล่าสุด?").setMessage("เก็บข้อมูลในเครื่องเท่านั้น • ส่งออกไฟล์เดิมก่อนหากต้องการเก็บไว้ • ต้องจอดและมีความเร็วสด").setNegativeButton("ยกเลิก",null).setPositiveButton("เริ่ม",(d,w)->{if(!start(a))Toast.makeText(a,"เริ่มไม่ได้ • จอดรถ รอ SDK หรือรอบันทึกก่อนหน้า",Toast.LENGTH_LONG).show();else Toast.makeText(a,"เริ่มบันทึกแล้ว",Toast.LENGTH_SHORT).show();}).show());
  button(a,l,"Stop + Save JSON",()->{finish("user stopped");Toast.makeText(a,"หยุดแล้ว • รอบันทึกไฟล์ ตรวจสถานะ saved",Toast.LENGTH_LONG).show();});
  if(Build.VERSION.SDK_INT>=29)button(a,l,"Stop + Export JSON to Downloads",()->exportDownloads(a));
  button(a,l,"Copy current diagnostics (ไม่ใช่ไฟล์บันทึกทั้งหมด)",()->{try{android.content.ClipboardManager c=a.getSystemService(android.content.ClipboardManager.class);if(c!=null)c.setPrimaryClip(android.content.ClipData.newPlainText("NAT signal",statusText(a)));}catch(Exception ex){Toast.makeText(a,"Copy unavailable",Toast.LENGTH_SHORT).show();}});
  AlertDialog d=NatCockpitStyle.dialog(a).setTitle("NAT V4.0 • Vehicle Signal Monitor").setView(sc).setPositiveButton("ปิด (ไม่หยุดบันทึก)",null).create();
  Runnable tick=new Runnable(){public void run(){if(!d.isShowing()||a.isDestroyed()||a.isFinishing())return;if(SafeMode.on(a,SafeMode.BYD_BATTERY))NatV33Telemetry.request();report.setText(statusText(a));MAIN.postDelayed(this,1000);}};
  d.setOnDismissListener(x->MAIN.removeCallbacks(tick));d.show();MAIN.post(tick);
 }
}
