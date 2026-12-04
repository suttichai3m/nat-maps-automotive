package app.morphe.extension.mapsautomotive.patches;
import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
/** Optional Android Car read-only API. No raw bus, hidden-service access, or privilege elevation. */
final class NatFieldTelemetry {
 private static final ExecutorService WORK=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"nat-standard-car");t.setDaemon(true);return t;});
 private static volatile long rangeAt=-1,tyreAt=-1,packAt=-1;private static volatile double sdkRange=Double.NaN,pack=Double.NaN;
 private static volatile String[] wheels={"—","—","—","—"};private static volatile String diag="Android Car: not checked";
 private static volatile Boolean lowTire;
 private static long requested=-10000;private static boolean busy;
 private static Object car,manager;
 static void range(double km){sdkRange=NatFieldRules.range(km)?km:Double.NaN;rangeAt=SystemClock.elapsedRealtime();}
 static double range(){return BydBatteryPatch.isActive()&&NatFieldRules.fresh(SystemClock.elapsedRealtime(),rangeAt,3500)?sdkRange:Double.NaN;}
 static String[] tires(){return BydBatteryPatch.isActive()&&NatFieldRules.fresh(SystemClock.elapsedRealtime(),tyreAt,25000)?wheels.clone():new String[]{"—","—","—","—"};}
 static Boolean lowTire(){return NatFieldRules.fresh(SystemClock.elapsedRealtime(),tyreAt,25000)?lowTire:null;}
 static String[] merge(String front,String rear,String[] standard){
  String[] n=(front+" / "+rear).split(" / ",-1);if(n.length!=4)n=new String[]{"—","—","—","—"};
  for(int i=0;i<4;i++)if("—".equals(n[i])&&standard!=null&&standard.length==4)n[i]=standard[i];
  return n;
 }
 static synchronized void request(Context c){
  long now=SystemClock.elapsedRealtime();if(c==null||busy||now-requested<10000)return;requested=now;
  if(!c.getPackageManager().hasSystemFeature("android.hardware.type.automotive")){diag="Android Car API: automotive feature absent";return;}
  busy=true;Context app=c.getApplicationContext();
  WORK.execute(()->{try{poll(app);}finally{synchronized(NatFieldTelemetry.class){busy=false;}}});
 }
 private static boolean granted(Context c,Class<?> type,String field){try{return c.checkSelfPermission((String)type.getField(field).get(null))==0;}catch(Throwable e){return false;}}
 private static double read(int property,int area,long maxAge)throws Exception{
  Class<?> cm=Class.forName("android.car.hardware.property.CarPropertyManager");
  Object value=cm.getMethod("getProperty",Class.class,int.class,int.class).invoke(manager,Float.class,property,area);
  if(value==null)return Double.NaN;
  Class<?> cv=Class.forName("android.car.hardware.CarPropertyValue");
  if(((Number)cv.getMethod("getStatus").invoke(value)).intValue()!=cv.getField("STATUS_AVAILABLE").getInt(null))return Double.NaN;
  long stamp=((Number)cv.getMethod("getTimestamp").invoke(value)).longValue()/1000000;
  if(!NatFieldRules.fresh(SystemClock.elapsedRealtime(),stamp,maxAge))return Double.NaN;
  Object n=cv.getMethod("getValue").invoke(value);return n instanceof Number?((Number)n).doubleValue():Double.NaN;
 }
 private static void poll(Context c){
  String[] next={"—","—","—","—"};StringBuilder b=new StringBuilder("Android Car");
  boolean warning=false;
  int thresholdMatches=0;
  try{
   Class<?> type=Class.forName("android.car.Car"),ids=Class.forName("android.car.VehiclePropertyIds");
   boolean t=granted(c,type,"PERMISSION_TIRES")||granted(c,type,"PERMISSION_TIRES_3P"),e=granted(c,type,"PERMISSION_ENERGY");
   b.append(" • tire permission=").append(t).append(" energy permission=").append(e);
   if(t||e){
    if(car==null){car=type.getMethod("createCar",Context.class).invoke(null,c);if(car==null)throw new IllegalStateException("Car service unavailable");}
    if(manager==null)manager=type.getMethod("getCarManager",String.class).invoke(car,type.getField("PROPERTY_SERVICE").get(null));
    if(manager==null)throw new IllegalStateException("property manager unavailable");
    if(t){
     Class<?> area=Class.forName("android.car.VehicleAreaWheel");
     int prop=ids.getField("TIRE_PRESSURE").getInt(null);
     String[] fields={"WHEEL_LEFT_FRONT","WHEEL_RIGHT_FRONT","WHEEL_LEFT_REAR","WHEEL_RIGHT_REAR"};
     int critical=0;
     try{critical=ids.getField("CRITICALLY_LOW_TIRE_PRESSURE").getInt(null);}catch(NoSuchFieldException unavailable){}
     for(int i=0;i<4;i++)try{
      int wheel=area.getField(fields[i]).getInt(null);
      double raw=read(prop,wheel,30000),psi=NatFieldRules.psi(raw);
      if(Double.isFinite(psi))next[i]=String.format(Locale.US,"%.1f*",psi);
      b.append("\n").append(fields[i]).append(" kPa=").append(raw);
      if(critical!=0&&Double.isFinite(psi)){
       double threshold=read(critical,wheel,Long.MAX_VALUE);
       if(Double.isFinite(NatFieldRules.psi(threshold))){thresholdMatches++;warning|=raw<=threshold;}
      }
     }catch(Exception|LinkageError ex){b.append("\n").append(fields[i]).append(": ").append(BydEnergyReader.describe(ex));}
    }
    if(e)try{pack=NatFieldRules.packKw(read(ids.getField("EV_BATTERY_INSTANTANEOUS_CHARGE_RATE").getInt(null),0,3000));packAt=SystemClock.elapsedRealtime();}catch(Throwable ex){pack=Double.NaN;b.append("\nBattery rate: ").append(BydEnergyReader.describe(ex));}
   }
  }catch(Throwable e){b.append("\n").append(BydEnergyReader.describe(e));car=null;manager=null;pack=Double.NaN;}
  lowTire=warning?Boolean.TRUE:thresholdMatches==4?Boolean.FALSE:null;
  wheels=next;tyreAt=SystemClock.elapsedRealtime();diag=b.toString();
 }
 static String status(){double kw=NatFieldRules.fresh(SystemClock.elapsedRealtime(),packAt,3000)?pack:Double.NaN;return diag+"\n* = Android Car TPMS (kPa → PSI)\nBYD SDK range: "+range()+" km\nBattery pack power (NOT cluster motor): "+(Double.isFinite(kw)?String.format(Locale.US,"%+.1f kW",kw):"—");}
}
