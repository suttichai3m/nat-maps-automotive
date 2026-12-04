package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.content.Context;

/** Read-only vehicle views do not use this guard. Forms check it again when saved. */
final class NatUiInteraction {
    private NatUiInteraction(){}
    static boolean stationary(){
        NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
        return !NatHistoryScreen.moving()&&fast!=null&&fast.speed==0;
    }
    static boolean canEdit(Activity a){
        if(a==null||a.isDestroyed()||a.isFinishing()||NatHistoryScreen.moving())return false;
        NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
        if(fast!=null&&Double.isFinite(fast.speed)&&fast.speed>0)return false;
        if(a.getPackageManager().hasSystemFeature("android.hardware.type.automotive")){
            Boolean restricted=NatVehicleData.distractionRestricted();
            if(restricted!=null)return !restricted;
        }
        return stationary();
    }
}
