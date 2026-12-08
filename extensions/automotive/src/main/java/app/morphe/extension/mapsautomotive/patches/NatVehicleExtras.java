package app.morphe.extension.mapsautomotive.patches;
import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.util.Locale;

/** Optional read-only SDK getters. No writes, no raw CAN feature scanning. */
final class NatVehicleExtras {
 static final class Values {
  final long at;final String driver,passenger,front,rear;
  Values(long at,String driver,String passenger,String front,String rear){this.at=at;this.driver=driver;this.passenger=passenger;this.front=front;this.rear=rear;}
 }
 private static volatile Values cached;
 private static long last=-1,initAc=-60000,initTyre=-60000;
 private static Object ac,tyre;
 private static Method temp,unit,state,pressure,signal,systemState,pressureByType,tyreTemperature;
 private static final String CAL="nat_tpms_calibration";
 private static Method optional(Class<?> t,String name){try{return t.getMethod(name,int.class);}catch(NoSuchMethodException e){return null;}}
 private static volatile String tyreDiag="TPMS: waiting for sample";
 private static volatile String rawWheels="{}";
 private static Object rawNumber(int v){return v==Integer.MIN_VALUE?org.json.JSONObject.NULL:v;}
 private static void put(org.json.JSONObject o,String k,Object v){try{o.put(k,v);}catch(org.json.JSONException ignored){}}
 static org.json.JSONObject rawSnapshot(){try{org.json.JSONObject o=new org.json.JSONObject(rawWheels);long t=o.optLong("elapsed_ms",-1),now=SystemClock.elapsedRealtime();o.put("read_age_ms",t>=0&&now>=t?now-t:org.json.JSONObject.NULL);return o;}catch(org.json.JSONException e){return new org.json.JSONObject();}}
 static String tyreDiagnostics(){return tyreDiag+"\n"+NatFieldTelemetry.status();}
 static void configure(android.app.Activity a){
  android.content.SharedPreferences p=a.getSharedPreferences(CAL,0);int n=p.getInt("pressure_mode",0);if(n<0||n>2)n=0;
  NatCockpitStyle.dialog(a).setTitle("TPMS • เลือกหน่วยหลังเทียบ 4 ล้อกับ OverDrive ขณะจอดเท่านั้น").setSingleChoiceItems(new String[]{"มาตรฐาน kPa (เดิม)","ByType / 10 = PSI (ยืนยันแล้ว)","ByType = kPa (ยืนยันแล้ว)"},n,(d,w)->{p.edit().putInt("pressure_mode",w).apply();d.dismiss();}).setNegativeButton("ปิด",null).show();
 }
 private static int mainZone,deputyZone,normal;private static int[] zones;
 private static int optionalConstant(Class<?> t,String name){try{return constant(t,name);}catch(Throwable e){return Integer.MIN_VALUE;}}
 private static String front="—",rear="—";private static long tyreAt=-1;
 static Values read(){Values v=cached;return BydBatteryPatch.isActive()&&v!=null&&NatSplitMath.fresh(SystemClock.elapsedRealtime(),v.at,3500)?v:null;}
 private static String raw(int x){return x==Integer.MIN_VALUE?"unavailable":Integer.toString(x);}
 private static int get(Method m,Object target,Object...args){try{Object v=m.invoke(target,args);return v instanceof Number?((Number)v).intValue():Integer.MIN_VALUE;}catch(Throwable e){return Integer.MIN_VALUE;}}
 private static int diagnosticGet(StringBuilder b,String name,Method m,Object target,Object...args){
  if(m==null){b.append(" ").append(name).append("=method missing");return Integer.MIN_VALUE;}
  try{Object v=BydEnergyReader.invoke(m,target,args);if(!(v instanceof Number)){b.append(" ").append(name).append("=non-numeric");return Integer.MIN_VALUE;}
   double n=((Number)v).doubleValue();b.append(" ").append(name).append("=").append(n);
   return Double.isFinite(n)&&n==Math.rint(n)&&n>Integer.MIN_VALUE&&n<=Integer.MAX_VALUE?(int)n:Integer.MIN_VALUE;
  }catch(Throwable e){b.append(" ").append(name).append("=").append(BydEnergyReader.describe(e));return Integer.MIN_VALUE;}
 }
 private static Object device(Class<?> type,Context c)throws Exception{return type.getMethod("getInstance",Context.class).invoke(null,NatSdkReadContext.readAll(c.getApplicationContext()));}
 private static int constant(Class<?> type,String name)throws Exception{return type.getField(name).getInt(null);}
 static void poll(Context c){
  long now=SystemClock.elapsedRealtime();if(c==null||(last>=0&&now-last<1000))return;last=now;
  if(ac==null&&now-initAc>=30000){initAc=now;try{
   Class<?> t=Class.forName("android.hardware.bydauto.ac.BYDAutoAcDevice");
   temp=t.getMethod("getTemprature",int.class);unit=t.getMethod("getTemperatureUnit");state=t.getMethod("getAcStartState");
   mainZone=constant(t,"AC_TEMPERATURE_MAIN");deputyZone=constant(t,"AC_TEMPERATURE_DEPUTY");
   ac=device(t,c);
  }catch(Throwable e){ac=null;ReportLog.i("NatVehicleExtras","AC named read unavailable");}}
  String d="—",p="—";
  if(ac!=null){int on=get(state,ac),u=get(unit,ac);
   if(on==0){d=p=NatV35Rules.climate(on,u,0);}else if(on==1&&u==1){d=NatV35Rules.climate(on,u,get(temp,ac,mainZone));p=NatV35Rules.climate(on,u,get(temp,ac,deputyZone));}
   if(on!=0&&on!=1&&u==Integer.MIN_VALUE){ac=null;initAc=now;}
  }
  if(tyre==null&&now-initTyre>=30000){initTyre=now;try{
   Class<?> t=Class.forName("android.hardware.bydauto.tyre.BYDAutoTyreDevice");
   pressure=optional(t,"getTyrePressureValue");signal=optional(t,"getTyreSignalState");
   pressureByType=optional(t,"getTyrePressureValueByType");tyreTemperature=optional(t,"getTyreTemperatureValue");
   normal=optionalConstant(t,"TYRE_SIGNAL_STATE_NORMAL");
   zones=new int[]{optionalConstant(t,"TYRE_COMMAND_AREA_LEFT_FRONT"),optionalConstant(t,"TYRE_COMMAND_AREA_RIGHT_FRONT"),optionalConstant(t,"TYRE_COMMAND_AREA_LEFT_REAR"),optionalConstant(t,"TYRE_COMMAND_AREA_RIGHT_REAR")};
   tyre=device(t,c);try{systemState=t.getMethod("getTyreSystemState");}catch(NoSuchMethodException e){systemState=null;}
   tyreDiag=tyre==null?"TPMS: device unavailable":"TPMS: SDK connected";
  }catch(Throwable e){tyre=null;tyreDiag="TPMS init: "+e.getClass().getSimpleName()+(e.getCause()==null?"":" / "+e.getCause().getClass().getSimpleName());ReportLog.i("NatVehicleExtras",tyreDiag);}}
  if(tyreAt<0||now-tyreAt>=10000){
   tyreAt=now;String[] v={"—","—","—","—"};
   org.json.JSONObject record=new org.json.JSONObject();org.json.JSONArray wheelRows=new org.json.JSONArray();put(record,"elapsed_ms",now);put(record,"permission",c.checkSelfPermission("android.permission.BYDAUTO_TYRE_GET"));put(record,"wheels",wheelRows);put(record,"sdk_connected",tyre!=null);
   if(tyre!=null){
    StringBuilder info=new StringBuilder("TPMS • raw diagnostic (not confirmed PSI)\nImplementation: "+tyre.getClass().getName());
    put(record,"implementation",tyre.getClass().getName());put(record,"system_raw",rawNumber(diagnosticGet(info,"system",systemState,tyre)));
    String[] labels={"FL","FR","RL","RR"};
    int selected=c.getSharedPreferences(CAL,0).getInt("pressure_mode",0);
    info.append("\nPermission TYRE_GET: ").append(c.checkSelfPermission("android.permission.BYDAUTO_TYRE_GET")).append(" • 0=granted");
    for(int i=0;i<4;i++){
     org.json.JSONObject w=new org.json.JSONObject();wheelRows.put(w);put(w,"wheel",labels[i]);put(w,"area",rawNumber(zones[i]));put(w,"normal_signal_code",rawNumber(normal));
     if(zones[i]==Integer.MIN_VALUE){info.append("\n").append(labels[i]).append(" zone constant missing");put(w,"status","AREA_UNAVAILABLE");continue;}
     info.append("\n").append(labels[i]).append(" area=").append(zones[i]);
     int st=diagnosticGet(info,"signal",signal,tyre,zones[i]),kpa=diagnosticGet(info,"kPa",pressure,tyre,zones[i]),typed=diagnosticGet(info,"ByType",pressureByType,tyre,zones[i]);
     int tempRaw=diagnosticGet(info,"tempRaw",tyreTemperature,tyre,zones[i]);put(w,"signal_raw",rawNumber(st));put(w,"pressure_kpa_raw",rawNumber(kpa));put(w,"pressure_by_type_raw",rawNumber(typed));put(w,"temperature_raw",rawNumber(tempRaw));put(w,"temperature_unit","unverified");put(w,"pressure_mode",selected);
     boolean normalSignal=NatSignalRules.normalSignal(st,normal);
     boolean noSignalApi=signal==null&&selected==0;
     double candidate=NatEvPlanRules.pressure(selected,kpa,typed);
     put(w,"status",NatSignalRules.tireStatus(zones[i],st,normal,signal!=null,candidate));put(w,"pressure_candidate_psi",Double.isFinite(candidate)?candidate:org.json.JSONObject.NULL);
     if(normalSignal||noSignalApi){
      double psi=candidate;
      if(Double.isFinite(psi))v[i]=String.format(Locale.US,noSignalApi?"~%.1f":"%.1f",psi);
     }
    }
    info.append("\nPressure mode: ").append(selected).append(" • ~ = ค่า kPa จาก SDK ที่ไม่มีตัวอ่านสถานะล้อ • Temperature raw unit not verified");
    info.append("\nNormal signal code: ").append(normal).append("\nรถจอดอาจพัก TPMS • ตรวจเทียบกับหน้าปัด");
    tyreDiag=info.toString();
   }
   front=v[0]+" / "+v[1];rear=v[2]+" / "+v[3];put(record,"detail",tyreDiag);rawWheels=record.toString();
  }
  String[] wheels=NatFieldTelemetry.merge(front,rear,NatFieldTelemetry.tires());
  cached=new Values(now,d,p,wheels[0]+" / "+wheels[1],wheels[2]+" / "+wheels[3]);
 }

}
