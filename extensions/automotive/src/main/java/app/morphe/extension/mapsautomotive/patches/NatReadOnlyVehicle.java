package app.morphe.extension.mapsautomotive.patches;
import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
/** Named, documented read-only SDK calls. Gear falls back to BydGear's read-only gearbox wrapper (V5.5.5). */
final class NatReadOnlyVehicle {
 static final class Values{final long at;final String gear,front,rear,lowVoltage;Values(long a,String g,String f,String r,String l){at=a;gear=g;front=f;rear=r;lowVoltage=l;}}
 private static long voltageRecorded=-1;
 private static String voltageStatus;
 private static volatile Values values;private static volatile String diag="Vehicle SDK • waiting";private static long last=-1,gearTry=-60000,bodyTry=-60000;
 private static Object gearbox,body;private static Class<?> gc,bc;private static Method gear,door,voltage,powerLevel;private static final int NA=Integer.MIN_VALUE;
 static Values read(){Values v=values;return BydBatteryPatch.isActive()&&v!=null&&NatSplitMath.fresh(SystemClock.elapsedRealtime(),v.at,15000)?v:null;}
 static String status(){return diag;}
 private static int constant(Class<?> c,String key){try{return c.getField(key).getInt(null);}catch(Throwable e){return NA;}}
 private static int get(Method m,Object o,Object... a){try{Object v=m.invoke(o,a);return v instanceof Number?((Number)v).intValue():NA;}catch(Throwable e){return NA;}}
 private static String match(Class<?> c,int raw,String prefix,String[] keys,String[] labels){if(c==null||raw==NA)return "—";String out="—";int count=0;for(int i=0;i<keys.length;i++)if(constant(c,prefix+keys[i])==raw){out=labels[i];count++;}return count==1?out:"—";}
 private static String door(String area){int z=constant(bc,"BODYWORK_CMD_DOOR_"+area);return z==NA?"—":match(bc,get(door,body,z),"BODYWORK_STATE_",new String[]{"OPEN","CLOSED"},new String[]{"เปิด","ปิด"});}
 private static final class GearReading {
  final long at;
  final String position;
  GearReading(long at,String position){this.at=at;this.position=position;}
 }
 private static volatile GearReading gearReading;
 private static final java.util.concurrent.atomic.AtomicBoolean gearRetry=new java.util.concurrent.atomic.AtomicBoolean();
 static void retryGearRead(){if("—".equals(freshGear()))gearRetry.set(true);}
 static String freshGear(){
  GearReading reading=gearReading;
  return BydBatteryPatch.isActive()&&reading!=null&&NatSplitMath.fresh(SystemClock.elapsedRealtime(),reading.at,1800)?reading.position:"—";
 }
 static void pollGear(Context c){
  long now=SystemClock.elapsedRealtime();
  GearReading previous=gearReading;
  if(previous!=null&&NatSplitMath.fresh(now,previous.at,900))return;
  // A parked settings request can retry a transient SDK bind on the existing telemetry worker.
  boolean missing=previous==null||"—".equals(previous.position)||!NatSplitMath.fresh(now,previous.at,1800);
  boolean retry=missing&&now-gearTry>=2000&&gearRetry.getAndSet(false);
  if(retry)gearbox=null;
  if(gearbox==null&&(retry||now-gearTry>=30000)){gearTry=now;try{gc=Class.forName("android.hardware.bydauto.gearbox.BYDAutoGearboxDevice");gear=gc.getMethod("getGearboxAutoModeType");gearbox=gc.getMethod("getInstance",Context.class).invoke(null,new NatSdkReadContext(c.getApplicationContext(),"android.permission.BYDAUTO_GEARBOX_GET","android.permission.BYDAUTO_GEARBOX_COMMON"));}catch(Throwable e){gearbox=null;}}
  String position=gearbox==null?"—":match(gc,get(gear,gearbox),"GEARBOX_AUTO_MODE_",
      new String[]{"P","R","N","D","S","M"},new String[]{"P","R","N","D","S","M"});
  // V5.5.5 SI (Claude): the direct read fails on DiLink (no BYDAUTO_GEARBOX_GET in the manifest), which left
  // the header at "BYD SEAL · —". Fall back to BydGear, the gear reader the floating map has used since V2.
  if("—".equals(position))position=legacyGear(c);
  gearReading=new GearReading(now,position);
  if(!"—".equals(position))gearRetry.set(false);
 }
 private static BydGear legacy;private static long legacyTry=-60000;private static volatile String legacyStatus="not tried";
 static String legacyGearStatus(){return legacyStatus;}
 private static String legacyGear(Context c){
  long now=SystemClock.elapsedRealtime();
  if(legacy==null&&now-legacyTry>=30000){legacyTry=now;BydGear reader=new BydGear();legacyStatus=reader.init(c);if(reader.ready())legacy=reader;}
  if(legacy==null)return "—";
  int value=legacy.read();
  switch(value){case BydGear.PARK:return "P";case BydGear.REVERSE:return "R";case BydGear.NEUTRAL:return "N";
   case BydGear.DRIVE:return "D";case BydGear.FORWARD:return "S";default:return "—";}
 }
 private static volatile String voltageFailure="UNKNOWN";
 private static volatile String voltageDetail="SDK ยังไม่ตอบกลับ";
 private static volatile String voltageStage="Not sampled";
 private static volatile int bodyworkPermission=-2;
 private static volatile long lastVoltageAt=-1;

 static String voltageLevel(){
  if("PERMISSION DENIED".equals(voltageFailure)||"UNSUPPORTED".equals(voltageFailure))return voltageFailure;
  Values sample=read();
  if(sample!=null&&"Normal".equals(sample.lowVoltage))return "NORMAL";
  if(sample!=null&&"Low".equals(sample.lowVoltage))return "LOW";
  return lastVoltageAt>=0&&!NatSplitMath.fresh(SystemClock.elapsedRealtime(),lastVoltageAt,15000)?"STALE":"UNKNOWN";
 }
 static String voltageDiagnostics(){
  return "BYDAutoBodyworkDevice.getBatteryVoltageLevel · "+voltageLevel()+" · "+voltageDetail
      +" · stage="+voltageStage+" · BYDAUTO_BODYWORK_GET="+bodyworkPermission;
 }

 private static void failure(Throwable error){
  Throwable cause=error instanceof InvocationTargetException&&error.getCause()!=null?error.getCause():error;
  if(cause instanceof SecurityException)voltageFailure="PERMISSION DENIED";
  else if(cause instanceof ClassNotFoundException||cause instanceof NoSuchMethodException
          ||cause instanceof UnsupportedOperationException)voltageFailure="UNSUPPORTED";
  else voltageFailure="UNKNOWN";
  voltageDetail=cause.getClass().getSimpleName();
 }

 private static String readVoltage(long now) {
  if(voltage==null){voltageFailure="UNSUPPORTED";voltageDetail="ไม่พบ method";return "—";}
  try {
   voltageStage="read warning getter";
   Object raw=voltage.invoke(body);
   String mapped=NatVehicleSignalRules.battery12v(raw,
       constant(bc,"BODYWORK_BATTERY_VOLTAGE_LEVEL_NORMAL"),constant(bc,"BODYWORK_BATTERY_VOLTAGE_LEVEL_LOW"));
   if(raw instanceof Enum<?>)voltageDetail="enum="+((Enum<?>)raw).name();
   else if(raw instanceof Number)voltageDetail="raw="+raw+" · "+raw.getClass().getSimpleName();
   else voltageDetail=raw==null?"raw=null":"ชนิดข้อมูล "+raw.getClass().getSimpleName();
   voltageDetail+=" · matched="+!"—".equals(mapped);
   voltageFailure="UNKNOWN";
   if(!"—".equals(mapped))lastVoltageAt=now;
   return mapped;
  }catch(Exception error){failure(error);return "—";}
 }
 static void poll(Context c){
  long now=SystemClock.elapsedRealtime();if(last>=0&&now-last<5000)return;last=now;
  bodyworkPermission=c.checkSelfPermission("android.permission.BYDAUTO_BODYWORK_GET");
  String g="—",f="—",r="—",v="—";
  pollGear(c);
  if(body==null&&now-bodyTry>=30000){bodyTry=now;try{voltageStage="resolve Bodywork class and getter";bc=Class.forName("android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice");try{door=bc.getMethod("getDoorState",int.class);}catch(NoSuchMethodException e){door=null;}try{voltage=bc.getMethod("getBatteryVoltageLevel");}catch(NoSuchMethodException e){voltage=null;}try{powerLevel=bc.getMethod("getPowerLevel");}catch(NoSuchMethodException ignored){powerLevel=null;}voltageStage="initialize Bodywork SDK";body=bc.getMethod("getInstance",Context.class).invoke(null,new NatSdkReadContext(c.getApplicationContext(),"android.permission.BYDAUTO_BODYWORK_GET","android.permission.BYDAUTO_BODYWORK_COMMON"));}catch(Throwable e){body=null;failure(e);}}
  if(body==null||powerLevel==null)NatVehicleData.powerLevel(null,body==null?voltageFailure:"Unsupported on this firmware");
  else try{NatVehicleData.powerLevel(powerLevel.invoke(body),"Unmapped SDK power code");}
  catch(ReflectiveOperationException|RuntimeException issue){NatVehicleData.powerLevel(null,NatVehicleData.errorName(issue));}
  g=freshGear();
  if(body!=null){f=door("LEFT_FRONT")+" / "+door("RIGHT_FRONT");r=door("LEFT_REAR")+" / "+door("RIGHT_REAR");v=readVoltage(now);}
  values=new Values(now,g,f,r,v);diag="Read-only SDK • gearbox="+(gearbox!=null||legacy!=null)+(gearbox==null&&legacy!=null?" (BydGear)":"")+" • bodywork="+(body!=null)+" • unknown values not inferred";
  if(BydBatteryPatch.isActive()&&("Normal".equals(v)||"Low".equals(v))
     &&(!v.equals(voltageStatus)||now-voltageRecorded>=180000)){
   NatHistoryStore.get(c).recordVoltageStatus(System.currentTimeMillis(),v);
   voltageStatus=v;voltageRecorded=now;
  }
 }
}
