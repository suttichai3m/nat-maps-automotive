package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;

/** Read-only vehicle views do not use this guard. Forms check it again when saved. */
final class NatUiInteraction {
    private NatUiInteraction(){}
    static boolean stationary(){
        NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
        return !NatHistoryScreen.moving()&&fast!=null&&fast.speed==0;
    }
    static boolean canEdit(Activity a){
        if(a==null||a.isDestroyed()||a.isFinishing())return false;
        Boolean restricted=NatVehicleData.distractionRestricted();
        if(restricted!=null)return !restricted;
        boolean inVehicle=a.getPackageManager().hasSystemFeature("android.hardware.type.automotive")
                ||"byd".equalsIgnoreCase(android.os.Build.MANUFACTURER)
                ||"byd".equalsIgnoreCase(android.os.Build.BRAND)
                ||(a.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_TYPE_MASK)
                    ==android.content.res.Configuration.UI_MODE_TYPE_CAR;
        return !inVehicle;
    }
    static String reason(){return "ระบบรถจำกัดการกรอกข้อมูล หรือยังตรวจสอบสิทธิ์ OEM ไม่ได้";}
}
