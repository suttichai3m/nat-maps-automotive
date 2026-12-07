package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;

final class NatAliTelemetry {
    private NatAliTelemetry() {}

    /** null means this is not a telemetry request. Empty means the measurement is unavailable. */
    static String answer(Activity activity,View root,String q){
        if(has(q,"soh","สุขภาพแบต"))return reading("Battery SOH");
        if(has(q,"แบตร้อน","แบตเตอรี่ร้อน","อุณหภูมิแบต","battery temperature","battery hot"))return reading("Battery Temperature");
        if(has(q,"อุณหภูมิแอร์","ac temperature"))return reading("AC Set Temperature");
        if(has(q,"อุณหภูมิภายนอก","outside temperature")){
            int temp=BydBatteryPatch.natFreshOutsideC();
            return temp==BydOutsideTemperature.UNAVAILABLE?"":temp+" °C";
        }
        if(has(q,"ลมยาง","tire pressure","tyre pressure","tpms")){
            NatVehicleExtras.Values v=NatVehicleExtras.read();
            return v==null?"": "Front / หน้า "+v.front+" • Rear / หลัง "+v.rear+" PSI";
        }
        if(has(q,"รีเจน","regen","power kw","กำลังไฟ")){
            NatDrivePower.Reading v=NatDrivePower.fresh();
            return measure(v==null?Double.NaN:v.kw,"kW");
        }
        if(has(q,"ความเร็ว","current speed","how fast")){
            NatV33Telemetry.Fast v=BydBatteryPatch.isActive()?NatV33Telemetry.fast():null;
            return measure(v==null?Double.NaN:v.speed,"km/h");
        }
        if(has(q,"odo","เลขไมล์","odometer")){
            NatV33Telemetry.Slow v=BydBatteryPatch.isActive()?NatV33Telemetry.slow():null;
            return measure(v==null?Double.NaN:v.odo,"km");
        }
        if(has(q,"gps","จีพีเอส"))return NatSplitScreen.aliGps(activity);
        if(has(q,"byd sdk","เอสดีเค"))return BydBatteryPatch.isActive()?"BYD SDK • Active":"";
        if(has(q,"วิ่งได้อีก","ระยะวิ่ง","real range","remaining range")){
            NatRealRange.Snapshot v=BydBatteryPatch.isActive()?NatRealRange.fresh():null;
            return v==null||!Double.isFinite(v.estimate.range)?"":measure(v.estimate.range,"km")+" • "+v.label();
        }
        if(has(q,"วันนี้ชาร์จไปกี่บาท","ค่าชาร์จจริงวันนี้","actual charging expense today")){
            Long cents=NatHistoryStore.get(activity).todayActualChargingCents();
            return cents==null?"":measure(cents/100.0,"THB • actual receipts");
        }
        if(has(q,"ค่าไฟ","electricity price","charging cost","วันนี้ขับ","วันนี้ใช้ไฟ","วันนี้ใช้พลังงาน","today distance","today energy","energy cost today","cost per km","ค่าไฟต่อกิโล"))return daily(activity,q);
        boolean arrival=has(q,"arrival battery","arrival soc","ถึงปลายทางแบต","แบตถึงปลายทาง","แบตที่ปลายทาง","แบตเหลือเมื่อถึง");
        boolean eta=has(q,"ถึงปลายทางกี่โมง","arrival time","what time will","eta");
        boolean distance=has(q,"เหลือระยะทาง","remaining distance","distance left");
        boolean required=has(q,"พลังงานที่ต้องใช้","พลังงานถึงปลายทาง","energy to destination");
        boolean charge=has(q,"ต้องแวะชาร์จ","need to charge");
        if(arrival||eta||distance||required||charge){
            NatPrediction.Snapshot forecast=NatPrediction.freshSnapshot();
            NatNavigationCard.RouteRead route=NatNativeGuidance.rerouting()||NatSplitScreen.gpsSignalLost(activity)
                    ?null:NatNavigationCard.splitRead(root,forecast);
            if(arrival||charge){
                NatRouteBattery.Reading reading=NatNavigationCard.cockpitReading(root,route,forecast,NatSplitScreen.gpsSignalLost(activity)).arrival;
                if(reading.percent==null)return "";
                String heading=reading.stale?"Arrival SOC · last known / ค่าล่าสุดที่ยืนยันได้":charge&&reading.percent<0?"แบตเตอรี่ไม่พอถึงปลายทาง":"Arrival SOC";
                return heading+" • "+NatBatteryFormat.text(reading.percent)+" • "+NatNavigationCard.arrivalStatus(reading);
            }
            if(route==null)return "";
            if(eta)return route.eta==null?"":route.eta;
            if(distance)return measure(route.km,"km");
            return measure(forecast!=null&&route.session==forecast.session?forecast.remainingKwh:Double.NaN,"kWh");
        }
        if(has(q,"แบตเหลือ","แบตเตอรี่ปัจจุบัน","current battery","battery percentage","battery level","soc")){
            NatSocHold.Value v=NatVehicleData.currentSoc();
            return v==null?"":NatBatteryFormat.text(v.percent)+(v.live?"":age(v.sampleElapsed));
        }
        return has(q,"แบตเตอรี่รถ","รถของฉัน","my car battery","my vehicle","charger availability","หัวชาร์จว่าง")?"":null;
    }

    private static String daily(Activity activity,String q){
        double rate=NatV33Telemetry.tariff(activity);
        boolean perKm=has(q,"ต่อกิโล","per km");
        if(!perKm&&!has(q,"วันนี้","today"))return measure(rate,"THB/kWh");
        NatV33Telemetry.Today data=NatV33Telemetry.today();
        if(data==null||data.pairs==0)return "";
        boolean cost=has(q,"ค่าไฟ","cost")||perKm;
        boolean energy=has(q,"ใช้ไฟ","พลังงาน","energy");
        double value=cost?NatDailyMath.cost(data.kwh,rate):energy?data.kwh:data.km;
        if(perKm)value=data.km>0?value/data.km:Double.NaN;
        if(!Double.isFinite(value))return "";
        String unit=perKm?"THB/km":cost?"THB":energy?"kWh":"km";
        return measure(value,unit)+(cost?" • Estimated":"")+(data.partial?" • Partial":"");
    }
    private static String reading(String name){
        String value=NatVehicleData.displayWithAge(name);
        return "N/A".equals(value)?"":value;
    }
    private static boolean has(String q,String... words){return NatAliCommand.has(q,words);}
    private static String measure(double value,String unit){
        return Double.isFinite(value)?String.format(Locale.ROOT,"%.1f %s",value,unit):"";
    }
    private static String age(long timestamp){
        return " • STALE "+Math.max(0,(SystemClock.elapsedRealtime()-timestamp)/1000)+" s";
    }
}
