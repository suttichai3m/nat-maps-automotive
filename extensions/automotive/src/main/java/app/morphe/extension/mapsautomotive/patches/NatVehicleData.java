package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Snapshot of allowlisted read-only signals. Never probes arbitrary IDs or rescales undocumented values. */
final class NatVehicleData {
    private static final long MAX_AGE = 30_000;
    private static final String NATIVE = "Native BYD SDK";
    private static final String AAOS = "Android CarProperty";
    private static final Map<String, Reading> readings = new LinkedHashMap<>();
    private static final Map<String, Long> lastReads = new LinkedHashMap<>();
    private static volatile Object car;
    private static Object propertyManager;
    private static final Map<String,Reading> lastGoodReadings=new LinkedHashMap<>();
    private static final NatSocHold currentSoc=new NatSocHold();
    private static Class<?> ids;
    private static Method getProperty;
    private static long nextBind;
    private static String androidStatus = "Not sampled";
    private static boolean verifiedOff, seenPowered;

    private NatVehicleData() {}

    static final class Reading {
        final String name, id, source, unit, state;
        final Object raw, value;
        final long wall, elapsed, lastGood;
        Reading(String name, String id, String source, String unit, String state,
                Object raw, Object value, long elapsed, long lastGood) {
            this.name=name; this.id=id; this.source=source; this.unit=unit; this.state=state;
            this.raw=raw; this.value=value; this.elapsed=elapsed; this.lastGood=lastGood;
            wall=System.currentTimeMillis();
        }
        boolean fresh() {
            return value!=null && !NatBatteryGuardian.telemetryPaused()
                    && NatBatteryRules.fresh(SystemClock.elapsedRealtime(), elapsed, MAX_AGE);
        }
        String display() {
            if (!fresh()) return "N/A";
            String reading=value instanceof Number ? String.format(Locale.US,"%.2f",((Number)value).doubleValue()) : value.toString();
            return unit.isEmpty()?reading:reading+" "+unit;
        }
        String status() {
            if (NatBatteryGuardian.telemetryPaused()) return "Paused · "+NatBatteryGuardian.status();
            return value!=null&&!fresh()?"Stale":state;
        }
    }

    private static synchronized void record(String name, String id, String source, String unit,
                                            Object raw, Object value, String state) {
        if(value!=null)lastReads.put(name,System.currentTimeMillis());
        Reading next=new Reading(name,id,source,unit,state,raw,value,SystemClock.elapsedRealtime(),lastReads.getOrDefault(name,-1L));
        readings.put(name,next);
        if(value!=null)lastGoodReadings.put(name,next);
        if("Main Battery SOC".equals(name)){
            currentSoc.observe(value instanceof Number?((Number)value).doubleValue():Double.NaN,
                    next.elapsed,next.wall,source,NatSocHold.SDK_SOC_FRESH_MS);
        }
    }

    static synchronized Reading get(String name) { return readings.get(name); }

    static synchronized String displayWithAge(String name){
        Reading latest=readings.get(name);
        if(latest!=null&&latest.fresh())return latest.display();
        Reading previous=lastGoodReadings.get(name);
        if(previous==null)return "N/A";
        return previous.value+(previous.unit.isEmpty()?"":" "+previous.unit)+" · STALE "+shortTime(previous.wall);
    }

    static Boolean distractionRestricted(){
        Object connection=car;
        if(connection==null)return null;
        try{
            Class<?> type=Class.forName("android.car.Car");
            Object manager=type.getMethod("getCarManager",String.class)
                .invoke(connection,type.getField("CAR_UX_RESTRICTION_SERVICE").get(null));
            if(manager==null)return null;
            Object restrictions=manager.getClass().getMethod("getCurrentCarUxRestrictions").invoke(manager);
            return restrictions==null?null:(Boolean)restrictions.getClass().getMethod("isRequiresDistractionOptimization").invoke(restrictions);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return null;}
    }

    static String voltageCaption() {
        Reading voltage=get("12V Battery Voltage");
        return voltage==null?"DiLink · ยังไม่มีตัวอ่านแรงดันเป็นโวลต์ที่ยืนยันได้":voltage.fresh()?voltage.source+" · "+shortTime(voltage.wall):voltage.status();
    }

    static Integer diagnosticSoc(){
        NatSocHold.Value soc=currentSoc();
        return soc!=null&&soc.live?soc.percent:null;
    }

    static synchronized NatSocHold.Value currentSoc(){
        long now=SystemClock.elapsedRealtime();
        boolean paused=NatBatteryGuardian.telemetryPaused()||!BydBatteryPatch.isActive();
        NatV33Telemetry.Fast fast=paused?null:NatV33Telemetry.fast();
        if(fast!=null)currentSoc.observe(fast.soc,fast.at,System.currentTimeMillis()-Math.max(0,now-fast.at),
                "Vehicle SDK",NatSocHold.FAST_SOC_FRESH_MS);
        return currentSoc.read(now,paused);
    }

    static String currentSocLabel(NatSocHold.Value soc){
        return soc==null?"NO SIGNAL":(soc.live?"LIVE":"STALE")+" "+shortTime(soc.sampleWall);
    }

    static String voltage() {
        Reading voltage=get("12V Battery Voltage");
        return voltage==null?"N/A":voltage.display();
    }

    private static String shortTime(long at) {
        return new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new java.util.Date(at));
    }

    static void observeNative(BydEnergyReader.Sample sample,double diagnosticSoc) {
        double soc=sample==null?diagnosticSoc:sample.soc;
        boolean valid=Double.isFinite(soc)&&soc>=0&&soc<=100;
        record("Main Battery SOC","getElecPercentageValue",NATIVE,"%",valid?soc:null,valid?soc:null,
                valid?"Available":"SDK SOC unavailable");
        NatDrivePower.Reading power=NatDrivePower.fresh();
        if(power!=null) record("Power / Regen","getEnginePower",NATIVE,"kW",power.kw,power.kw,"Existing signed motor power");
        NatVehicleExtras.Values extras=NatVehicleExtras.read();
        if(extras!=null){
            record("TPMS Front","NatVehicleExtras",NATIVE,"psi",extras.front,extras.front,"Existing calibrated decoder");
            record("TPMS Rear","NatVehicleExtras",NATIVE,"psi",extras.rear,extras.rear,"Existing calibrated decoder");
            record("AC Set Temperature","NatVehicleExtras",NATIVE,"",extras.driver+" / "+extras.passenger,
                    extras.driver+" / "+extras.passenger,"Driver / passenger");
        }
        record("12V Warning","getBatteryVoltageLevel",NATIVE,"",NatReadOnlyVehicle.voltageDiagnostics(),
                "NORMAL".equals(NatReadOnlyVehicle.voltageLevel())||"LOW".equals(NatReadOnlyVehicle.voltageLevel())
                    ?NatReadOnlyVehicle.voltageLevel():null,NatReadOnlyVehicle.voltageLevel());
    }

    static void observeRawPack(String current,String bus,String min,String max){
        record("HV Battery Current","STATISTIC_INSTANTANEOUS_CURRENT",NATIVE,"A",current,null,
                "Raw only · conversion measured on another BYD model");
        record("DC Bus Voltage","ENERGY_DC_BUS_VOLTAGE",NATIVE,"V",bus,null,
                "Raw only · pack voltage and Seal scaling unconfirmed");
        record("Cell Min / Max","STATISTIC_LOWEST / HIGHEST_BATTERY_VOLTAGE",NATIVE,"V",
                min==null&&max==null?null:String.valueOf(min)+" / "+String.valueOf(max),null,
                "Raw only · validate the scale on Seal before calculating delta");
    }

    static void observeHealth(){
        try{
            JSONObject health=BydBatteryPatch.natHealthSnapshot();
            if(health!=null){
                long age=health.optLong("soh_read_age_s",-1);
                Object raw=health.opt("soh_raw");
                Object value=age>=0&&age<=900&&!health.isNull("soh_percent")?health.opt("soh_percent"):null;
                record("Battery SOH","BYD BMS SOH",NATIVE,"%",raw,value,value==null?"Unavailable or stale":"Available");
                JSONObject temp=health.optJSONObject("temp_c");
                JSONObject rawTemp=health.optJSONObject("temp_raw");
                long temperatureAge=health.optLong("temp_read_age_s",-1);
                value=temp!=null&&temperatureAge>=0&&temperatureAge<=30&&!temp.isNull("average")?temp.opt("average"):null;
                record("Battery Temperature","BYD BMS average",NATIVE,"°C",rawTemp==null?null:rawTemp.opt("average"),
                        value,value==null?"Unavailable or stale":"Available");
            }
        }catch(JSONException ignored){}
    }

    static void powerLevel(Object raw, String state) {
        String label=NatBatteryRules.powerMode(raw);
        if("ON".equals(label)||"ACC".equals(label)||"READY".equals(label))seenPowered=true;
        record("BYD Power Mode","getPowerLevel",NATIVE,"",raw,label,
                "OFF".equals(label)&&!seenPowered?"Initial OFF needs an observed transition":label==null?state:"Available");
        boolean initialOff="OFF".equals(label)&&!seenPowered;
        record("ACC","getPowerLevel",NATIVE,"",raw,label==null||initialOff?null:
                ("OFF".equals(label)?"OFF":"ON"),initialOff?"Initial OFF needs an observed transition":
                label==null?state:"Available");
        record("Vehicle READY","getPowerLevel",NATIVE,"",raw,
                "READY".equals(label)?"YES":("OFF".equals(label)&&seenPowered)||"ACC".equals(label)?"NO":null,
                label==null?state:("ON".equals(label)||"OFF".equals(label)&&!seenPowered?"READY not established":"Available"));
        verifiedOff="OFF".equals(label)&&seenPowered;
    }

    static boolean verifiedOff() { return verifiedOff; }

    static void readAndroid(Context app) {
        if (androidDisabled(app)) return;
        if (propertyManager == null && SystemClock.elapsedRealtime() >= nextBind) {
            nextBind=SystemClock.elapsedRealtime()+60_000;
            try {
                Class<?> type=Class.forName("android.car.Car");
                ids=Class.forName("android.car.VehiclePropertyIds");
                car=type.getMethod("createCar",Context.class).invoke(null,app.getApplicationContext());
                if(car==null){androidStatus="Car service unavailable";return;}
                propertyManager=type.getMethod("getCarManager",String.class).invoke(car,type.getField("PROPERTY_SERVICE").get(null));
                if(propertyManager==null){androidStatus="Property manager unavailable";pauseVehicleSources();return;}
                getProperty=Class.forName("android.car.hardware.property.CarPropertyManager").getMethod("getProperty",Class.class,int.class,int.class);
                androidStatus="Connected";
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                androidStatus=errorName(error);pauseVehicleSources();return;
            }
        }
        if(propertyManager==null||getProperty==null)return;
        readProperty("AAOS Ignition","IGNITION_STATE",Integer.class,"enum");
        readProperty("AAOS Traction Battery Energy","EV_BATTERY_LEVEL",Float.class,"Wh");
        readProperty("AAOS Outside Temperature","ENV_OUTSIDE_TEMPERATURE",Float.class,"°C");
    }

    private static boolean androidDisabled(Context app) {
        if(NatBatteryGuardian.telemetryPaused())return true;
        if(app.getPackageManager().hasSystemFeature("android.hardware.type.automotive"))return false;
        androidStatus="Firmware does not advertise Android Automotive CarService";
        return true;
    }

    private static void readProperty(String label,String field,Class<?> type,String unit) {
        String id=field;
        try {
            int propertyId=ids.getField(field).getInt(null);
            id=String.format(Locale.ROOT,"0x%08X",propertyId);
            Object property=getProperty.invoke(propertyManager,type,propertyId,0);
            if(property==null){record(label,id,AAOS,unit,null,null,"Unavailable");return;}
            Class<?> properties=Class.forName("android.car.hardware.CarPropertyValue");
            int state=((Number)properties.getMethod("getStatus").invoke(property)).intValue();
            if(state!=0){record(label,id,AAOS,unit,state,null,"CarProperty status "+state);return;}
            Object raw=properties.getMethod("getValue").invoke(property);
            long nanos=((Number)properties.getMethod("getTimestamp").invoke(property)).longValue();
            boolean valid=raw instanceof Number&&Double.isFinite(((Number)raw).doubleValue())
                    && NatBatteryRules.fresh(SystemClock.elapsedRealtime(),nanos/1_000_000,MAX_AGE);
            record(label,id,AAOS,unit,raw,valid?raw:null,valid?"Available":"Missing or stale property timestamp");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            record(label,id,AAOS,unit,null,null,errorName(error));
        }
    }

    static String errorName(Throwable failure) {
        Throwable actual=failure instanceof InvocationTargetException&&failure.getCause()!=null?failure.getCause():failure;
        if(actual instanceof SecurityException)return "Permission denied";
        if(actual instanceof NoSuchMethodException||actual instanceof ClassNotFoundException||actual instanceof NoSuchFieldException)
            return "Unsupported on this firmware";
        return actual.getClass().getSimpleName();
    }

    static void pauseVehicleSources() {
        Object connection=car;
        car=null;propertyManager=null;getProperty=null;
        if(connection!=null)try{connection.getClass().getMethod("disconnect").invoke(connection);}
        catch(ReflectiveOperationException|RuntimeException ignored){}
    }

    static void resumeVehicleSources() { nextBind=0; }

    private static Object safeJson(Object value) {
        if(value==null)return JSONObject.NULL;
        if(value instanceof Number&&!Double.isFinite(((Number)value).doubleValue()))return JSONObject.NULL;
        return value;
    }

    static synchronized JSONObject report() throws JSONException {
        JSONArray signals=new JSONArray();
        for(Reading r:readings.values()) signals.put(row(r));
        for(String name:new String[]{"12V Battery Voltage","12V Battery SOC","12V Charging Status","DC-DC Status",
                "HV Battery Voltage","HV Battery Current","Individual Cell Voltages","Cell Min / Max","Cell Delta",
                "Cabin Temperature","Tire Pressure Warning","Instant Energy Consumption","Monthly Energy Cost"}) {
            if(!readings.containsKey(name))signals.put(row(new Reading(name,"",NATIVE,
                name.endsWith("Voltage")?"V":"","No confirmed numeric getter / scaling for this firmware",
                null,null,-1,-1)));
        }
        return new JSONObject().put("schema","nat_battery_intelligence_v1")
                .put("firmware",Build.DISPLAY).put("sdk",Build.VERSION.SDK_INT)
                .put("captured_wall_ms",System.currentTimeMillis())
                .put("guardian",NatBatteryGuardian.status()).put("aaos",androidStatus)
                .put("vehicle_service","No permitted vendor contract validated")
                .put("carbridge","No authorized read-only endpoint configured").put("signals",signals);
    }

    private static JSONObject row(Reading r) throws JSONException {
        return new JSONObject().put("property",r.name).put("property_id",r.id).put("source",r.source).put("unit",r.unit)
                .put("status",r.status()).put("permission","Permission denied".equals(r.state)?"DENIED":r.value==null?"UNVERIFIED":"READ_ALLOWED")
                .put("raw",safeJson(r.raw)).put("converted",safeJson(r.fresh()?r.value:null))
                .put("display",r.display()).put("timestamp_ms",r.elapsed<0?JSONObject.NULL:r.wall)
                .put("last_success_ms",r.lastGood<0?JSONObject.NULL:r.lastGood)
                .put("last_known",safeJson(lastGoodReadings.containsKey(r.name)?lastGoodReadings.get(r.name).value:null));
    }
}
