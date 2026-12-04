package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;

/** Read-only vehicle views do not use this guard. Forms check it again when saved. */
final class NatUiInteraction {
    private NatUiInteraction(){}
    static boolean stationary(){
        NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
        return !NatHistoryScreen.moving()&&fast!=null&&fast.speed==0;
    }
    static boolean canEdit(Activity a){
        return usable(a)&&decision(a)==NatEditAccessRules.Decision.ALLOW;
    }
    private static boolean usable(Activity a){return a!=null&&!a.isDestroyed()&&!a.isFinishing();}
    private static NatEditAccessRules.Decision decision(Activity a){
        boolean aaos=a.getPackageManager().hasSystemFeature("android.hardware.type.automotive");
        boolean byd=bydName(android.os.Build.MANUFACTURER)||bydName(android.os.Build.BRAND);
        boolean carMode=(a.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_TYPE_MASK)
                ==android.content.res.Configuration.UI_MODE_TYPE_CAR;
        if(!aaos&&!byd&&!carMode)return NatEditAccessRules.Decision.ALLOW;
        NatEditAccessRules.Oem oem=NatOemEditAccess.read(a);
        if(oem!=NatEditAccessRules.Oem.NO_FRAMEWORK||aaos||!byd)
            return NatEditAccessRules.decide(oem,aaos,byd,carMode,"",false);
        NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
        return NatEditAccessRules.decide(oem,false,true,carMode,NatReadOnlyVehicle.freshGear(),
                NatHistoryScreen.moving()||fast!=null&&Double.isFinite(fast.speed)&&fast.speed>0);
    }
    private static boolean bydName(String name){
        String normalized=name.trim().toUpperCase(java.util.Locale.ROOT);
        return normalized.equals("BYD")||normalized.startsWith("BYD ");
    }
    static void whenEditable(Activity a,Runnable open){
        waitForPolicy(a,open,10);
    }
    static void protectEditor(Activity a,AlertDialog dialog,View form){
        java.util.IdentityHashMap<View,Boolean> disabled=new java.util.IdentityHashMap<>();
        form.post(new Runnable(){
            @Override public void run(){
                if(!usable(a)||!dialog.isShowing())return;
                NatEditAccessRules.Decision current=decision(a);
                if(current==NatEditAccessRules.Decision.OEM_RESTRICTED){
                    android.widget.Toast.makeText(a,reason(current),android.widget.Toast.LENGTH_LONG).show();
                    dialog.dismiss();return;
                }
                boolean allowed=current==NatEditAccessRules.Decision.ALLOW;
                if(!allowed&&disabled.isEmpty()){
                    View focused=form.findFocus();
                    if(focused!=null){
                        android.view.inputmethod.InputMethodManager ime=a.getSystemService(android.view.inputmethod.InputMethodManager.class);
                        if(ime!=null)ime.hideSoftInputFromWindow(focused.getWindowToken(),0);
                        focused.clearFocus();
                    }
                    setEditingEnabled(form,disabled);
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    android.widget.Toast.makeText(a,reason(current)+" · เก็บค่าที่กรอกไว้",android.widget.Toast.LENGTH_LONG).show();
                }else if(allowed&&!disabled.isEmpty()){
                    disabled.forEach(View::setEnabled);disabled.clear();
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                }
                form.postDelayed(this,500);
            }
        });
    }
    private static void setEditingEnabled(View view,java.util.Map<View,Boolean> disabled){
        disabled.put(view,view.isEnabled());view.setEnabled(false);
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)setEditingEnabled(group.getChildAt(i),disabled);
        }
    }
    private static void waitForPolicy(Activity a,Runnable open,int retries){
        if(!usable(a))return;
        NatEditAccessRules.Decision result=decision(a);
        if(result==NatEditAccessRules.Decision.ALLOW){open.run();return;}
        if(retries>0&&(result==NatEditAccessRules.Decision.WAIT||result==NatEditAccessRules.Decision.LEGACY_PARK_REQUIRED)){
            if(result==NatEditAccessRules.Decision.LEGACY_PARK_REQUIRED){
                NatReadOnlyVehicle.retryGearRead();NatV33Telemetry.request();
            }
            a.getWindow().getDecorView().postDelayed(()->waitForPolicy(a,open,retries-1),250);
            return;
        }
        android.widget.Toast.makeText(a,reason(result),android.widget.Toast.LENGTH_LONG).show();
    }
    private static String reason(NatEditAccessRules.Decision result){
        switch(result){
            case OEM_RESTRICTED:return "ระบบรถจำกัดการกรอกข้อมูลในขณะนี้";
            case LEGACY_PARK_REQUIRED:return "ยังยืนยันสถานะจอดจากรถไม่ได้";
            default:return "ยังตรวจสอบสิทธิ์กรอกข้อมูลจากระบบรถไม่ได้";
        }
    }
    static String reason(){return "ระบบรถจำกัดการกรอกข้อมูล หรือยังตรวจสอบสิทธิ์ OEM ไม่ได้";}
}
