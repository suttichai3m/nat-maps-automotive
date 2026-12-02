package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.location.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.lang.ref.WeakReference;

/** Dedicated native viewport, with a separately owned dashboard and footer.
 * Never reparent the renderer. Restore native layout on unverified geometry.
 */
final class NatSplitScreen {
 private static final String OWN="nat_v201_overlay";
 private static final WeakHashMap<Activity,State> states=new WeakHashMap<>();
 private static volatile Motion sample;
 private static final class Motion {final long at;final double speed;Motion(long t,double s){at=t;speed=s;}}
 static void observe(long at,double speed){sample=new Motion(at,speed);}
 static boolean active(Activity a){return attached(states.get(a));}
 private static boolean attached(State s){
  return s!=null&&s.host!=null&&s.nativeView!=null&&s.nativeView.getParent()==s.host
    &&s.footer!=null&&s.footer.getParent()==s.host
    &&matchesAttachment(s,s.navigation,NatSplitMath.NAVIGATION)&&matchesAttachment(s,s.panel,NatSplitMath.BYD);
 }
 private static boolean matchesAttachment(State s,View v,int flag){
  return NatSplitMath.has(s.layout,flag)?v!=null&&v.getParent()==s.host:v==null;
 }
 static boolean ownsRoot(View root){
  if(root==null)return false;
  for(State s:states.values())if(attached(s)&&s.panel!=null&&s.host.getRootView()==root)return true;
  return false;
 }
 static Rect mapBounds(View root){
  for(State s:states.values())if(attached(s)&&s.host.g…9664 tokens truncated…ตราสิ้นเปลือง","ระยะทาง / ETA","อุณหภูมิแอร์","ระยะทาง / พลังงานวันนี้","ค่าไฟต่อหน่วย / ค่าไฟวันนี้","อุณหภูมิภายนอก / แบต","ลมยางหน้า / หลัง","SOH / BYD","GPS"};
 private static android.content.SharedPreferences customPrefs(Activity a){return a.getSharedPreferences("nat_v36_dashboard",0);}
 private static void applyCustom(Activity a,State s){
  if(s.detailsBody==null)return;
  boolean driver=NatDriverWork.dashboard(a),clean=customPrefs(a).getBoolean("minimal_drive",false);
  for(int i=0;i<s.detailsBody.getChildCount();i++){View v=s.detailsBody.getChildAt(i);Object tag=v.getTag();boolean show=!driver;if(v==s.driverSummary)show=driver;else if(tag instanceof String&&((String)tag).startsWith("nat_custom_")){String key=((String)tag).substring(11);show=!driver&&customPrefs(a).getBoolean(key,true)&&(!clean||key.equals("power")||key.equals("route"));}else if(clean)show=false;v.setVisibility(show?View.VISIBLE:View.GONE);}
  if(s.driverSummary!=null&&driver)set(s.driverSummary,NatDriverWork.summary(a));
 }
 static void personalize(Activity a){
  if(!active(a)||!a.hasWindowFocus())return;
  String[] names={"Smart Driving • ซ่อนรายละเอียดเสริม","Driver Dashboard"};
  boolean[] values={customPrefs(a).getBoolean("minimal_drive",false),NatDriverWork.dashboard(a)};
  new android.app.AlertDialog.Builder(a).setTitle("Personalization • ตั้งค่าขณะจอด").setMultiChoiceItems(names,values,(d,i,b)->values[i]=b).setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",(d,w)->{customPrefs(a).edit().putBoolean("minimal_drive",values[0]).apply();NatDriverWork.dashboard(a,values[1]);State s=states.get(a);if(s!=null)applyCustom(a,s);}).show();
 }
 static void customize(Activity a){
  State current=states.get(a);
  if(!active(a)||current==null||current.panel==null||!a.hasWindowFocus())return;
  boolean[] selected=new boolean[CUSTOM_KEYS.length];for(int i=0;i<selected.length;i++)selected[i]=customPrefs(a).getBoolean(CUSTOM_KEYS[i],true);
  new android.app.AlertDialog.Builder(a).setTitle("Custom Dashboard").setMultiChoiceItems(CUSTOM_NAMES,selected,(d,i,b)->selected[i]=b)
   .setNegativeButton("ยกเลิก",null).setNeutralButton("แสดงทั้งหมด",(d,w)->{android.content.SharedPreferences.Editor editor=customPrefs(a).edit();for(String k:CUSTOM_KEYS)editor.remove(k);editor.apply();State s=states.get(a);if(s!=null)applyCustom(a,s);})
   .setPositiveButton("บันทึก",(d,w)->{android.content.SharedPreferences.Editor e=customPrefs(a).edit();for(int i=0;i<selected.length;i++)e.putBoolean(CUSTOM_KEYS[i],selected[i]);e.apply();State s=states.get(a);if(s!=null)applyCustom(a,s);}).show();
 }
 private static void listen(Activity a,State s){
  if(s.listener!=null)return;
  try{
   if(a.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
   s.lm=a.getSystemService(LocationManager.class);if(s.lm==null||!s.lm.isProviderEnabled(LocationManager.GPS_PROVIDER)){s.lm=null;return;}
   s.listener=new LocationListener(){public void onLocationChanged(Location l){
    if(s.listener!=this||s.panel==null||!a.hasWindowFocus())return;
    long t=l.getElapsedRealtimeNanos()/1000000,now=SystemClock.elapsedRealtime();
    if(!NatSplitMath.fresh(now,t,3000)||t<s.fixAt||!l.hasAccuracy()||!Float.isFinite(l.getAccuracy())||l.getAccuracy()<0)return;
    s.fixAt=t;
    if(!l.hasBearing()||!l.hasSpeed()||l.getAccuracy()>25||(l.hasBearingAccuracy()&&l.getBearingAccuracyDegrees()>30)){s.turn=s.bearing=Double.NaN;s.bearingAt=-1;return;}
    s.turn=NatSplitMath.turn(s.bearing,l.getBearing(),l.getSpeed()*3.6,t-s.bearingAt);s.bearing=l.getBearing();s.bearingAt=t;
   }public void onProviderDisabled(String x){s.fixAt=s.bearingAt=-1;s.turn=s.bearing=Double.NaN;}
    public void onProviderEnabled(String x){s.gpsRetryAt=0;}public void onStatusChanged(String x,int y,Bundle z){}};
   s.lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,500,0,s.listener,Looper.getMainLooper());
   s.gpsListeningAt=SystemClock.elapsedRealtime();
  }catch(RuntimeException e){stopGps(s);}
 }
 private static String fmt(double v,String u){return Double.isFinite(v)?String.format(Locale.US,"%.1f %s",v,u):"—";}
 private static void set(TextView v,String value){if(!value.contentEquals(v.getText()))v.setText(value);}
 // Called after the native summary has been refreshed in this same UI tick.
 static void refreshDashboard(Activity a,View root){
  State s=states.get(a);if(s!=null&&active(a)&&a.hasWindowFocus()){if(s.evButton!=null){String label=NatMinimalEv.layerButtonLabel(a);if(!label.contentEquals(s.evButton.getText())){s.evButton.setText(label);s.evButton.setContentDescription(label);}}
   NatPrediction.Snapshot forecast=NatPrediction.freshSnapshot();
   NatNavigationCard.RouteRead route=NatNavigationCard.splitRead(root,forecast);
   if(s.smartButton!=null)set(s.smartButton,SendToCarLinks.hasPendingRoute()?"Smart EV • มีปลายทางรอ":"Smart EV");
   if(s.navigation!=null)refreshNavigation(a,s,route);
   if(s.panel!=null)update(a,s,route,forecast);
   s.uiAt=SystemClock.elapsedRealtime();
  }
 }
 private static void editTariff(Activity a,State s){
  if(active(a))NatTariffDialog.show(a,()->updateDaily(a,s));
 }
 private static void updateDaily(Activity a,State s){
  if(s.tariff==null)return;
  double price=NatV33Telemetry.tariff(a);NatV33Telemetry.Today t=NatV33Telemetry.today();
  set(s.tariff,String.format(Locale.US,"฿%.2f",price));
  set(s.todayKm,fmt(t==null?Double.NaN:t.km,"km"));set(s.todayEnergy,fmt(t==null?Double.NaN:t.kwh,"kWh"));
  double cost=t==null?Double.NaN:NatDailyMath.cost(t.kwh,price);
  set(s.todayCost,Double.isFinite(cost)?String.format(Locale.US,"฿%.2f",cost):"—");
  NatV36Daily.Summary times=NatV36Daily.read(a);set(s.todayDuration,times==null?"—":NatV36Daily.duration(times.moving));
  double observed=t!=null&&t.detailPairs>0?Math.max(0,t.observedNet):Double.NaN,covered=t!=null&&t.detailPairs>0?t.observedKm:Double.NaN;
  set(s.todayRate,fmt(NatDailyMath.forecastRate(observed,covered),"kWh/100km"));double per=NatDailyMath.perKm(NatDailyMath.cost(observed,price),covered);set(s.todayPerKm,Double.isFinite(per)?String.format(Locale.US,"฿%.2f/km",per):"—");
  if(t==null)set(s.dayNote,"รอข้อมูลรถ • เริ่มนับจากการเปิดแอปวันนี้");
  else {
   double missing=Math.max(0,t.km-t.observedKm);
   String coverage=t.km>0?String.format(Locale.US,"วัดพลังงาน %.1f/%.1f km (%.0f%%)",t.observedKm,t.km,100*t.observedKm/t.km):"ยังไม่มีระยะที่วัดพลังงาน";
   set(s.dayNote,coverage+" • ระยะขาดข้อมูล "+String.format(Locale.US,"%.1f km",missing)+"\nเริ่มนับเมื่อแอปอ่าน ODO • ไม่ใช่ยอดรถทั้งวัน • ไม่รวมการชาร์จ");
  }
 }
 static void refreshFast(Activity a){
  State s=states.get(a);if(s==null||s.panel==null||!active(a)||!a.hasWindowFocus()||!BydBatteryPatch.isActive())return;
  NatV33Telemetry.request();NatV33Telemetry.Fast f=NatV33Telemetry.fast();
  updatePower(s);
  if(f==null){refreshZoom(s);return;}
  Integer soc=NatSplitMath.current(f.soc);if(soc!=null)batteryStatus(s,s.soc,soc,reserve(a),false);
  if(Double.isFinite(f.speed))set(s.speed,fmt(f.speed,"km/h"));
  refreshZoom(s);
 }
 private static void metricLabel(TextView value,String label){if(value!=null&&value.getParent() instanceof LinearLayout){View v=((LinearLayout)value.getParent()).getChildAt(0);if(v instanceof TextView)set((TextView)v,label);}}
 private static double reserve(Activity a){
  float value=a.getSharedPreferences("nat_v34_smart_ev",0).getFloat("reserve",15f);
  return Float.isFinite(value)&&value>=0&&value<=100?value:15;
 }
 private static void batteryStatus(State s,TextView value,Integer percent,double reserve,boolean held){
  int color=percent==null?muted(s):percent<=0?(s.dark?0xffff9696:0xffae2323)
      :percent<reserve?(s.dark?0xffffcb73:0xff875300):(s.dark?0xff5ceab6:0xff006744);
  ((NatBatteryGauge)value).reading(percent,color,held);
 }
 private static void updatePower(State s){
  if(s.power==null)return;
  NatDrivePower.Reading direct=BydBatteryPatch.isActive()?NatDrivePower.fresh():null;
  double kw=direct!=null?direct.kw:Double.NaN;
  String label=direct!=null?NatDrivePowerRules.label(kw,direct.speed):"POWER / REGEN • ไม่มีข้อมูล";
  set(s.power,Double.isFinite(kw)?String.format(Locale.US,kw==0?"%.0f kW":"%+.0f kW",kw):"—");
  if(s.power.getParent() instanceof LinearLayout){View v=((LinearLayout)s.power.getParent()).getChildAt(0);if(v instanceof TextView)set((TextView)v,label);}
  s.power.setTextColor(direct!=null&&NatDrivePowerRules.regen(kw,direct.speed)?green(s):direct!=null&&kw>0?blue(s):fg(s));
 }
 private static void update(Activity a,State s,NatNavigationCard.RouteRead route,NatPrediction.Snapshot f){
  long now=SystemClock.elapsedRealtime();Motion m=sample;
  NatV33Telemetry.request();NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
  double speed=fast!=null&&Double.isFinite(fast.speed)?fast.speed:m==null||!BydBatteryPatch.isActive()?Double.NaN:NatSplitMath.speed(m.speed,now,m.at,15000);
  double turn=NatSplitMath.fresh(now,s.bearingAt,3000)&&Double.isFinite(speed)&&speed>=5?s.turn:Double.NaN;
  NatLiveEnergy.Reading live=NatPrediction.liveReading();
  boolean finalKnown=route!=null&&f!=null&&NatStabilityMath.matches(route.soc,route.km,f.google,f.km);
  boolean stopKnown=route!=null&&f!=null&&f.charges>0&&NatStabilityMath.matches(route.soc,route.km,f.next,f.nextKm);
  Integer current=NatSplitMath.current(fast!=null&&Double.isFinite(fast.soc)?fast.soc:live.soc);
  boolean resolvedFinal=route!=null&&f!=null&&route.session>=0&&route.session==f.session
      &&(finalKnown||stopKnown)&&NatSplitMath.validSoc(f.google);
  Integer arrival=NatSplitMath.arrival(resolvedFinal,resolvedFinal?f.google:null,route==null?null:route.soc);

  ((View)s.arrival.getParent()).setVisibility(View.VISIBLE);
  String arrivalTitle=stopKnown&&!resolvedFinal?"แบตเมื่อถึงจุดชาร์จ":resolvedFinal?"แบตเมื่อถึงปลายทาง":"แบตเมื่อถึง (Maps)";
  if(route!=null&&route.held)arrivalTitle+=" • ข้อมูลล่าสุด";
  set(s.arrivalLabel,arrivalTitle);
  double reserve=reserve(a);

  metricLabel(s.soc,current!=null&&current<reserve?"แบตปัจจุบัน • เหลือน้อย":"แบตเตอรี่ปัจจุบัน");
  batteryStatus(s,s.soc,current,reserve,false);
  batteryStatus(s,s.arrival,arrival,reserve,route!=null&&route.held);
  Integer destinationSoc=stopKnown&&!resolvedFinal?null:arrival;
  boolean fresh=route!=null&&!route.held&&!NatNativeGuidance.rerouting();
  if(s.rescue!=null){
   boolean recalc=NatNativeGuidance.rerouting()||(route!=null&&route.held);
   boolean recommend=a.getSharedPreferences("nat_v34_smart_ev",0).getBoolean("recommend_below_reserve",true);
   s.rescue.update(fresh?destinationSoc:null,reserve,fast==null?null:NatSplitMath.current(fast.soc),
       resolvedFinal?f:null,recalc,route==null?-1:route.session,recommend);
   int normalVisibility=s.rescue.unsafe()?View.GONE:View.VISIBLE;
   if(s.normalMetrics.getVisibility()!=normalVisibility)s.normalMetrics.setVisibility(normalVisibility);
  }
  set(s.speed,fmt(speed,"km/h"));
  String motion=!Double.isFinite(speed)?"ข้อมูลความเร็ว —":speed<=1?"จอดนิ่ง  •  PARKED":!Double.isFinite(turn)?"เคลื่อนที่  •  ทิศทาง —":turn<-3?"แนวโน้มเลี้ยวซ้าย":turn>3?"แนวโน้มเลี้ยวขวา":"แนวโน้มขับตรง";
  int motionColor=!Double.isFinite(speed)?muted(s):speed<=1?green(s):Double.isFinite(turn)&&Math.abs(turn)>3?(s.dark?0xffe8b66d:0xff945313):blue(s);
  if(!motion.contentEquals(s.heading.getText())||s.heading.getCurrentTextColor()!=motionColor||s.heading.getBackground()==null){
   set(s.heading,motion);s.heading.setTextColor(motionColor);
   s.heading.setBackground(bg(a,s.dark?0xff1a2c3b:0xfff6f7f9,s.dark?0xff344a5d:0xffcddbe4,10));
  }
  NatV33Telemetry.Slow tele=BydBatteryPatch.isActive()?NatV33Telemetry.slow():null;
  updatePower(s);
  NatRealRange.Snapshot actual=BydBatteryPatch.isActive()?NatRealRange.fresh():null;
  set(s.range,fmt(actual==null?Double.NaN:actual.estimate.range,"km"));
  metricLabel(s.range,"NAT Real Range · "+(actual==null?"Insufficient Data":actual.label()));
  set(s.sdkRange,fmt(NatFieldTelemetry.range(),"km"));
  set(s.learnedRate,fmt(actual==null?Double.NaN:actual.estimate.consumption,"kWh/100km"));
  set(s.odo,tele!=null&&Double.isFinite(tele.odo)?String.format(Locale.US,"%,.1f km",tele.odo):"—");
  NatVehicleExtras.Values extra=NatVehicleExtras.read();
  set(s.acDriver,extra==null?"—":extra.driver);set(s.acPassenger,extra==null?"—":extra.passenger);
  int outside=BydBatteryPatch.natFreshOutsideC();set(s.outside,outside==BydOutsideTemperature.UNAVAILABLE?"—":outside+"°C");
  set(s.tyresFront,extra==null?"—":extra.front);set(s.tyresRear,extra==null?"—":extra.rear);
  String temp="N/A",health="—",thermal="NO SIGNAL";try{
   org.json.JSONObject j=BydBatteryPatch.natHealthSnapshot();
   if(j!=null){long age=j.optLong("soh_read_age_s",-1),ta=j.optLong("temp_read_age_s",-1);
    org.json.JSONObject t=j.optJSONObject("temp_c");
    if(age>=0&&age<=3600&&!j.isNull("soh_percent"))health=j.optString("soh_percent")+"%";
    thermal=NatThermalWarning.dataStatus(ta,t);
    if(thermal.startsWith("AVAILABLE")||thermal.startsWith("PARTIAL")){
     Object average=t.opt("average");
     if(average instanceof Number&&((Number)average).doubleValue()>=-30&&((Number)average).doubleValue()<=70)temp=average+"°C";
    }
   }
  }catch(Exception ignored){}
  set(s.battTemp,temp);set(s.motorTemp,"N/A");set(s.thermalStatus,thermal.split(" • ",2)[0]);set(s.soh,health);updateDaily(a,s);
  boolean finalMatch=route!=null&&!route.held&&f!=null&&route.session==f.session&&NatStabilityMath.matches(route.soc,route.km,f.google,f.km);
  double energy=finalMatch&&Double.isFinite(f.remainingKwh)&&f.remainingKwh>=0?f.remainingKwh:Double.NaN;
  boolean estimated=false;
  if(!Double.isFinite(energy)&&route!=null&&!route.held&&f!=null&&f.charges==0){
   // Same destination evidence, fresh no-charge snapshot and live SOC only; never estimate from a next charging stop.
   double freshSoc=fast!=null&&Double.isFinite(fast.soc)?fast.soc:live.soc;
   energy=NatReadableRules.estimate(f.soc,f.google,f.km,f.capacity,route.soc,route.km,freshSoc);
   estimated=Double.isFinite(energy);
  }
  boolean held=false;
  double energyKm=route==null?Double.NaN:route.km;
  if(finalMatch&&Double.isFinite(energy)&&!estimated&&route.panel.get()!=null){
   s.forecastAt=now;s.forecastSession=f.session;s.forecastPanel=new WeakReference<>(route.panel.get());s.forecastEnergy=energy;s.forecastKm=route.km;s.forecastSoc=route.soc;
  }else if(!Double.isFinite(energy)&&route!=null&&f!=null&&route.session==f.session&&s.forecastPanel!=null&&s.forecastPanel.get()!=null&&s.forecastPanel.get()==route.panel.get()&&NatFieldRules.hold(now,s.forecastAt,f.session,s.forecastSession,route.soc,s.forecastSoc,route.km,s.forecastKm)){
   energy=s.forecastEnergy;energyKm=s.forecastKm;held=true;
  }else if(route==null||f==null||f.session!=s.forecastSession||s.forecastPanel==null||s.forecastPanel.get()!=route.panel.get()){s.forecastAt=-1;s.forecastPanel=null;}
  set(s.remaining,fmt(energy,"kWh"));set(s.rate,fmt(NatDailyMath.forecastRate(energy,energyKm),"kWh/100km"));
  metricLabel(s.remaining,held?"พลังงาน • ล่าสุด":estimated?"พลังงานที่ต้องใช้อีก ≈":"พลังงานที่ต้องใช้อีก (Maps)");
  metricLabel(s.rate,held?"สิ้นเปลือง • ล่าสุด":estimated?"สิ้นเปลืองคาดการณ์ ≈":"สิ้นเปลืองคาดการณ์ (Maps)");
  set(s.distance,route!=null&&Double.isFinite(route.km)?routeDistance(route.km):"—");
  String eta=route==null?null:route.eta;set(s.eta,eta==null?"—":eta);
  String gps;
  if(a.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED)gps="No permission";
  else if(s.lm==null||!s.lm.isProviderEnabled(LocationManager.GPS_PROVIDER))gps="Unavailable";
  else gps=NatSplitMath.fresh(now,s.fixAt,3000)?"FIX":s.fixAt>=0?"STALE":"NO FIX";
  set(s.gps,gps);s.gps.setTextColor("FIX".equals(gps)?green(s):muted(s));
  String byd="—";try{org.json.JSONObject v=BydBatteryPatch.diagnosticSnapshot();String state=v.optString("status","unknown");byd="fresh".equals(state)?"Fresh":state.equals("inactive")?"Inactive":"No fresh data";}catch(Exception ignored){}
  NatReadOnlyVehicle.Values vehicle=NatReadOnlyVehicle.read();if(vehicle!=null&&!vehicle.gear.equals("—"))byd+=" • "+vehicle.gear;
  set(s.byd,byd);s.byd.setTextColor(byd.startsWith("Fresh")?green(s):muted(s));
  applyCustom(a,s);refreshZoom(s);

 }
 private static final class Icon extends Drawable {
  final int kind,color;final Paint p=new Paint(3);
  Icon(int kind,int color){this.kind=kind;this.color=color;}
  public void draw(Canvas c){Rect b=getBounds();c.save();c.translate(b.centerX(),b.centerY());c.scale(b.width()/28f,b.height()/28f);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
   Path path=new Path();switch(kind){
    case 0:path.moveTo(2,-12);path.lineTo(-9,1);path.lineTo(-1,1);path.lineTo(-3,12);path.lineTo(9,-3);path.lineTo(1,-3);path.close();c.drawPath(path,p);break;
    case 1:c.drawLine(-11,10,11,10,p);path.moveTo(-10,4);path.lineTo(-4,-3);path.lineTo(2,1);path.lineTo(10,-9);c.drawPath(path,p);c.drawLine(4,-9,10,-9,p);c.drawLine(10,-9,10,-3,p);break;
    case 2:for(int y=-8;y<=8;y+=8){c.drawCircle(-9,y,1,p);c.drawLine(-4,y,10,y,p);}break;
    case 3:c.drawCircle(0,0,10,p);c.drawLine(-7,7,7,-7,p);break;
    case 4:c.drawCircle(0,0,11,p);c.drawCircle(0,-5,1,p);c.drawLine(0,-1,0,6,p);break;
    case 7:c.drawRoundRect(-12,-6,12,7,3,3,p);c.drawLine(-8,-6,-5,-11,p);c.drawLine(-5,-11,5,-11,p);c.drawLine(5,-11,8,-6,p);c.drawCircle(-7,8,2,p);c.drawCircle(7,8,2,p);break;
    case 8:for(int k=0;k<6;k++){c.drawLine(0,0,0,-11,p);c.drawLine(0,-6,-3,-9,p);c.drawLine(0,-6,3,-9,p);c.rotate(60);}break;
    case 6:c.drawRoundRect(-11,-10,11,10,3,3,p);path.moveTo(2,-8);path.lineTo(-5,1);path.lineTo(0,1);path.lineTo(-2,8);path.lineTo(5,-1);path.lineTo(0,-1);path.close();c.drawPath(path,p);break;
    default:c.drawRoundRect(-11,-9,11,9,2,2,p);c.drawLine(3,-9,3,9,p);
   }c.restore();}
  public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
}
