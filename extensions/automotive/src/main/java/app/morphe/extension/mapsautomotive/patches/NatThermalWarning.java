package app.morphe.extension.mapsautomotive.patches;

import org.json.JSONObject;

/** Data availability is not evidence of thermal safety. No temperature-derived overheat thresholds. */
final class NatThermalWarning {
    private NatThermalWarning(){}
    static String dataStatus(long age, JSONObject t){
        if(age<0 || t==null)return "NO SIGNAL";
        if(age>180)return "STALE • ข้อมูลเก่า";
        Integer a=value(t,"average"),h=value(t,"highest"),l=value(t,"lowest");
        if(a==null && h==null && l==null)return "NO VALID READING";
        if((h!=null && l!=null && h<l)||(a!=null && ((h!=null && a>h)||(l!=null && a<l))))return "INVALID • ข้อมูลไม่สอดคล้อง";
        return a!=null && h!=null && l!=null?"AVAILABLE • ไม่ใช่การยืนยันความปลอดภัย":"PARTIAL • ข้อมูลไม่ครบ";
    }
    private static Integer value(JSONObject t,String key){
        Object raw=t.opt(key);
        if(!(raw instanceof Number))return null;
        double n=((Number)raw).doubleValue();
        // Existing SDK decoder's validity interval, not an overheat threshold.
        return Double.isFinite(n)&&n==Math.rint(n)&&n>=-30&&n<=70?(int)n:null;
    }
    static String warningStatus(){
        return "UNKNOWN • ยังไม่มีสัญญาณเตือน ECU/BMS ที่ยืนยันได้";
    }
    static String guidance(){
        return "หากหน้าปัด BYD เตือนแบตเตอรี่แรงดันสูงร้อนเกินไป ให้หยุดรถอย่างปลอดภัยเพื่อให้ระบบเย็นลง\n"
            +"หากไฟเตือนแบตเตอรี่ร้อนเกินไปกะพริบ ให้หยุดรถในที่ปลอดภัยทันทีและออกจากรถโดยเร็ว\n"
            +"หากไฟเตือนน้ำหล่อเย็นมอเตอร์ร้อนเกินไป ให้หยุดรถอย่างปลอดภัยและปฏิบัติตามคู่มือรถ\n"
            +"NAT Maps ยังไม่ยืนยันการอ่านสัญญาณเตือน ECU/BMS โดยตรง ให้ยึดหน้าปัดและคู่มือรถเป็นหลัก";
    }
}
