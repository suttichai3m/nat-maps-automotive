package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;

/** Queries the public OEM UX service independently of vehicle telemetry and Battery Guardian. */
final class NatOemEditAccess {
    private static final Map<Integer,NatOemEditAccess> DISPLAYS=new HashMap<>();
    private static final Executor BIND=Executors.newSingleThreadExecutor();
    private volatile Object manager;
    private volatile Method read;
    private volatile Method restricted;
    private volatile NatEditAccessRules.Oem availability=NatEditAccessRules.Oem.UNAVAILABLE;
    private long retryAt;
    private boolean binding;
    private NatOemEditAccess(){}

    static NatEditAccessRules.Oem read(Activity a){
        android.view.Display display=a.getWindowManager().getDefaultDisplay();
        int id=display.getDisplayId();
        NatOemEditAccess access;
        synchronized(DISPLAYS){access=DISPLAYS.computeIfAbsent(id,key->new NatOemEditAccess());}
        return access.policy(a.getApplicationContext(),display);
    }
    private NatEditAccessRules.Oem policy(Context app,android.view.Display display){
        Object source=manager;
        if(source!=null){
            try {
                Object result=read.invoke(source);
                if(result==null)return NatEditAccessRules.Oem.UNAVAILABLE;
                return Boolean.TRUE.equals(restricted.invoke(result))
                        ?NatEditAccessRules.Oem.RESTRICTED:NatEditAccessRules.Oem.ALLOWED;
            }catch(ReflectiveOperationException|RuntimeException|LinkageError failed){
                manager=null;availability=NatEditAccessRules.Oem.UNAVAILABLE;
                Object expired=connection;connection=null;
                if(expired!=null)BIND.execute(()->{
                    try{expired.getClass().getMethod("disconnect").invoke(expired);}
                    catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){}
                });
            }
        }
        synchronized(this){
            if(availability==NatEditAccessRules.Oem.NO_FRAMEWORK)return availability;
            long now=SystemClock.elapsedRealtime();
            if(!binding&&now>=retryAt){
                // V5.5.7 (Claude): keep the last known answer while retrying; only the first try is PENDING.
                if(retryAt==0)availability=NatEditAccessRules.Oem.PENDING;
                retryAt=now+3000;
                binding=true;
                BIND.execute(()->{
                    try{bind(app,display);}
                    finally{synchronized(this){binding=false;}}
                });
            }
            return availability;
        }
    }
    private void bind(Context app,android.view.Display display){
        Object car=null;Class<?> type;
        try{type=Class.forName("android.car.Car");}
        catch(ClassNotFoundException missing){availability=NatEditAccessRules.Oem.NO_FRAMEWORK;return;}
        catch(RuntimeException|LinkageError failed){availability=NatEditAccessRules.Oem.UNAVAILABLE;return;}
        try{
            Object existing=connection;
            if(existing==null){
                car=type.getMethod("createCar",Context.class).invoke(null,app.createDisplayContext(display));
                connection=car;
            }else car=existing;
            if(car==null){availability=NatEditAccessRules.Oem.UNAVAILABLE;return;}
            Object service=type.getMethod("getCarManager",String.class).invoke(car,type.getField("CAR_UX_RESTRICTION_SERVICE").get(null));
            if(service==null){availability=NatEditAccessRules.Oem.UNAVAILABLE;return;}
            read=Class.forName("android.car.drivingstate.CarUxRestrictionsManager").getMethod("getCurrentCarUxRestrictions");
            restricted=Class.forName("android.car.drivingstate.CarUxRestrictions").getMethod("isRequiresDistractionOptimization");
            manager=service;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError failed){
            availability=NatEditAccessRules.Oem.UNAVAILABLE;
        }
    }
    private volatile Object connection;
}
