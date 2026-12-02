package app.morphe.extension.mapsautomotive.patches;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Recorded intervals only, not ignition time. Charging log is explicitly user-started/ended. */
final class NatV36Daily {
 static final class Summary{final long moving,stopped;Summary(long m,long s){moving=m;stopped=s;}}
 static final class Energy{final long at;final double soc,kwh,speed;Energy(long at,double soc,double kwh,double speed){this.at=at;this.soc=soc;this.kwh=kwh;this.speed=speed;}}
 private static volatile Energy energy;
 private static long previous=-1;private static String previousDay="";private static double previousSpeed=Double.NaN;
 private static SharedPreferences pref(Context c){return c.getSharedPreferences("nat_v36_stats",0);}
 private static String day(long wall){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);f.setTimeZone(TimeZone.getTimeZone("Asia/Bangkok"));return f.format(new Date(wall));}
 static synchronized void observe(Context c,BydEnergyReader.Sample s){
  energy=new Energy(s.elapsed,s.soc,s.energy,s.speedKmh);
  SharedPreferences p=pref(c);String d=day(s.wall);boolean same=d.equals(p.getString("day",""));
  if(p.contains("charge_start")&&Double.isFinite(s.speedKmh)&&s.speedKmh>1&&s.speedKmh<=250&&!p.getBoolean("charge_moved",false))p.edit().putBoolean("charge_moved",true).apply();
  long m=same?p.getLong("moving",0):0,z=same?p.getLong("stopped",0):0;
  long dt=s.elapsed-previous;
  int kind=d.equals(previousDay)?NatV36Rules.interval(dt,previousSpeed,s.speedKmh):0;
  if(kind==1)m+=dt;else if(kind==2)z+=dt;
  p.edit().putString("day",d).putLong("moving",m).putLong("stopped",z).apply();
  previous=s.elapsed;previousDay=d;previousSpeed=s.speedKmh;
 }
 static Summary read(Context c){SharedPreferences p=pref(c);return day(System.currentTimeMillis()).equals(p.getString("day",""))?new Summary(p.getLong("moving",0),p.getLong("stopped",0)):null;}
 static String duration(long ms){long n=ms/60000;return (n/60)+" ชม. "+(n%60)+" นาที";}
 static Energy energy(){Energy e=energy;return BydBatteryPatch.isActive()&&e!=null&&NatSplitMath.fresh(SystemClock.elapsedRealtime(),e.at,15000)&&Double.isFinite(e.kwh)&&e.kwh>=0&&e.kwh<=150?e:null;}
 static boolean manualChargeActive(Context c){
  SharedPreferences p=pref(c);
  return p.contains("charge_start")&&!p.getBoolean("charge_moved",false);
 }
 static String chargeStatus(Context c){SharedPreferences p=pref(c);return p.contains("charge_start")?"มีช่วงชาร์จที่เริ่มบันทึกไว้":"ยังไม่ได้เริ่มบันทึกช่วงชาร์จ";}
 static synchronized String beginCharge(Context c){
  SharedPreferences p=pref(c);Energy e=energy();if(p.contains("charge_start"))return "มีช่วงที่เปิดอยู่แล้ว";
  if(e==null||!NatV36Rules.stopped(e.speed))return "ต้องมีข้อมูลรถสดและรถหยุดนิ่ง";
  boolean saved=p.edit().putLong("charge_start",System.currentTimeMillis()).putFloat("charge_kwh",(float)e.kwh)
      .putFloat("charge_soc",(float)e.soc).putFloat("charge_rate",(float)NatV33Telemetry.tariff(c)).remove("charge_moved").commit();
  return saved?"เริ่มบันทึกแล้ว (ด้วยตนเอง)":"บันทึกการเริ่มชาร์จไม่ได้";
 }
 static synchronized String endCharge(Context c){
  SharedPreferences p=pref(c);Energy e=energy();long start=p.getLong("charge_start",0),now=System.currentTimeMillis();
  if(start<=0)return "ยังไม่ได้เริ่มบันทึก";if(p.getBoolean("charge_moved",false))return "พบรถเคลื่อนที่ระหว่างช่วงที่บันทึก • ยกเลิกช่วงนี้ก่อน";if(e==null||!NatV36Rules.stopped(e.speed))return "ต้องมีข้อมูลรถสดและรถหยุดนิ่ง";
  double kwh=NatV36Rules.chargeDelta(p.getFloat("charge_kwh",Float.NaN),e.kwh,now-start);
  if(!Double.isFinite(kwh))return "ข้อมูลไม่สอดคล้อง • ไม่บันทึกค่าไฟ";
  double rate=p.getFloat("charge_rate",7f);
  if(!NatDailyMath.validRate(rate))return "อัตราค่าไฟไม่ถูกต้อง";
  String id=java.util.UUID.nameUUIDFromBytes(("nat-manual-charge:"+start).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
  try{
   org.json.JSONObject row=new org.json.JSONObject().put("id",id).put("start_ms",start).put("end_ms",now)
      .put("start_soc",socValue(p.getFloat("charge_soc",Float.NaN))).put("end_soc",socValue(e.soc))
      .put("energy_kwh",kwh).put("rate",rate);
   NatHistoryStore.get(c).saveCharging(row,false);
  }catch(Exception failure){return "บันทึก SQLite ไม่สำเร็จ · ลองอีกครั้ง";}
  cancelCharge(c);NatCloudSync.schedule(c);
  return "บันทึกแล้ว · "+chargingLine(now,kwh,rate,now-start);
 }
 private static Object socValue(double value){return Double.isFinite(value)&&value>=0&&value<=100?value:org.json.JSONObject.NULL;}
 private static String chargingLine(long end,double energy,double rate,long durationMs){
  return String.format(Locale.US,"%s • %.1f kWh สุทธิจาก BMS • ฿%.2f ประมาณ • %s",
      day(end),energy,NatDailyMath.cost(energy,rate),duration(durationMs));
 }

 static synchronized void cancelCharge(Context c){pref(c).edit().remove("charge_start").remove("charge_kwh").remove("charge_rate").remove("charge_moved").remove("charge_soc").commit();}
 static String history(Context c){
  StringBuilder history=new StringBuilder();
  try{
   org.json.JSONArray rows=NatHistoryStore.get(c).charging(false);
   for(int i=0;i<rows.length();i++){
    org.json.JSONObject r=rows.getJSONObject(i);
    long end=r.getLong("end_ms");
    history.append(chargingLine(end,r.getDouble("energy_kwh"),r.getDouble("rate"),end-r.getLong("start_ms"))).append('\n');
   }
  }catch(Exception unavailable){history.append("อ่านประวัติ SQLite ไม่ได้\n");}
  String legacy=pref(c).getString("history","");
  if(!legacy.isEmpty())history.append("ประวัติเดิม · เก็บตามที่บันทึกไว้\n").append(legacy);
  return history.length()==0?"ยังไม่มีประวัติ":history.toString();
 }
}
