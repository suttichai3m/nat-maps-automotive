package app.morphe.extension.mapsautomotive.patches;

import android.os.SystemClock;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Read-only snapshot of the active CarNavUiState in Maps Automotive 26.10.120003.E. */
public final class NatNativeGuidance {
    private static volatile Snapshot latest;
    private static volatile long reroutingAt = -1;
    private static volatile long idleAt = -1;

    static boolean verifiedIdle() {
        long age = SystemClock.elapsedRealtime() - idleAt;
        return idleAt >= 0 && age >= 0 && age <= 4000;
    }

    static boolean rerouting() {
        long age = SystemClock.elapsedRealtime() - reroutingAt;
        return reroutingAt >= 0 && age >= 0 && age <= 4000;
    }
    private static volatile Bindings bindings;
    private NatNativeGuidance() {}

    static final class Maneuver {
        final int meters;
        final String kind, side, road, icon;
        Maneuver(int meters,String kind,String side,String road,String icon) {
            this.meters=meters; this.kind=kind; this.side=side; this.road=road; this.icon=icon;
        }
        String distance() {
            if(meters<0) return "—";
            return meters<1000
                    ? meters+" ม." : String.format(Locale.ROOT,"%.1f กม.",meters/1000.0);
        }
        String arrow() {
            boolean left="SIDE_LEFT".equals(side), right="SIDE_RIGHT".equals(side);
            switch(kind) {
                case "STRAIGHT": return "↑";
                case "TURN": case "COUNTED_TURN": return left?"↰":right?"↱":"";
                case "FORK": case "MERGE": case "ON_RAMP": case "OFF_RAMP":
                    return left?"↖":right?"↗":"";
                case "UTURN": return left?"↶":right?"↷":"";
                case "DESTINATION": return "⚑";
                // The type alone does not specify the circulation or exit angle.
                default: return "";
            }
        }
        String label() {
            boolean left="SIDE_LEFT".equals(side),right="SIDE_RIGHT".equals(side);
            switch(kind) {
                case "STRAIGHT": return "ตรงไป";
                case "TURN": case "COUNTED_TURN": return left?"เลี้ยวซ้าย":right?"เลี้ยวขวา":"เลี้ยว";
                case "FORK": return left?"เข้าทางแยกซ้าย":right?"เข้าทางแยกขวา":"ทางแยก";
                case "MERGE": return "รวมทาง";
                case "UTURN": return "กลับรถ";
                case "ROUNDABOUT_ENTER": return "เข้าวงเวียน";
                case "ROUNDABOUT_EXIT": return "ออกจากวงเวียน";
                case "ROUNDABOUT_ENTER_AND_EXIT": return "ผ่านวงเวียน";
                case "ON_RAMP": return "ขึ้นทางเชื่อม";
                case "OFF_RAMP": return "ออกทางเชื่อม";
                case "DESTINATION": return "ถึงปลายทาง";
                default: return "";
            }
        }
    }

    static final class Snapshot {
        final long at;
        final Maneuver current;
        final List<Maneuver> upcoming;
        Snapshot(Maneuver current,List<Maneuver> upcoming) {
            this.at=SystemClock.elapsedRealtime();this.current=current;
            this.upcoming=Collections.unmodifiableList(upcoming);
        }
    }

    /** Called after the native UI model is built, before the native views are bound. */
    public static void capture(Object model) {
        if(model==null||!"jdb".equals(model.getClass().getName())) { invalidate();return; }
        try {
            Bindings b=bindings;
            if(b==null) bindings=b=new Bindings(model.getClass());
            Object progress=b.progress.get(model);
            boolean rerouting = b.rerouting.getBoolean(model);
            long now = SystemClock.elapsedRealtime();
            reroutingAt = rerouting ? now : -1;
            idleAt = progress == null && !rerouting ? now : -1;
            if(progress==null||rerouting||!b.onRoute.getBoolean(progress)
                    ||b.arrived.getBoolean(progress)){latest=null;return;}
            Object step=b.current.get(progress);
            Object route=b.route.get(progress);
            if(step==null||route==null){latest=null;return;}
            Maneuver current=b.read(step,b.meters.getInt(progress));
            if(current==null){latest=null;return;}
            List<Maneuver> future=new ArrayList<>(4);
            int number=b.number.getInt(step);
            for(int i=0;i<4;i++){
                Object next=b.next.get(step);
                if(next==null||b.previous.get(next)!=step) break;
                int nextNumber=b.number.getInt(next);
                if(nextNumber<=number) break;
                Maneuver turn=b.read(next,b.segmentMeters.getInt(next));
                if(turn==null) break;
                future.add(turn);
                step=next;number=nextNumber;
            }
            latest=new Snapshot(current,future);
        } catch(ReflectiveOperationException|RuntimeException incompatible) {
            invalidate();
        }
    }

    static Snapshot fresh() {
        Snapshot value=latest;
        if(value==null)return null;
        long age=SystemClock.elapsedRealtime()-value.at;
        return age>=0&&age<=4000?value:null;
    }

    static void invalidate() { latest=null; idleAt=-1; reroutingAt=-1; }

    private static final class Bindings {
        final Field progress,rerouting,route,current,onRoute,arrived,meters,next,previous,number,segmentMeters,kind,side,text,icon;
        Bindings(Class<?> model) throws ReflectiveOperationException {
            progress=field(model,"d","wjl");
            rerouting=field(model,"l","boolean");
            Class<?> p=progress.getType();
            route=field(p,"b","nbm");current=field(p,"c","nby");meters=field(p,"h","int");
            onRoute=field(p,"p","boolean");arrived=field(p,"r","boolean");
            Class<?> step=current.getType();
            next=field(step,"J","nby");previous=field(step,"K","nby");
            number=field(step,"g","int");segmentMeters=field(step,"j","int");
            kind=field(step,"c","aemy");side=field(step,"d","ajcs");
            text=field(step,"n","android.text.Spanned");
            icon=field(step,"C","java.lang.String");
        }
        private static Field field(Class<?> cls,String name,String expected) throws NoSuchFieldException {
            Field value=cls.getField(name);
            if(!expected.equals(value.getType().getName()))throw new NoSuchFieldException(name);
            return value;
        }
        Maneuver read(Object step,int meters) throws ReflectiveOperationException {
            Object mode=kind.get(step), turn=side.get(step);
            if(!(mode instanceof Enum)||meters<0||meters>2_000_000)return null;
            String road=NatNavigationSummary.normalize((CharSequence)text.get(step));
            if(road.length()>160)road=road.substring(0,160);
            String image=(String)icon.get(step);
            return new Maneuver(meters,((Enum<?>)mode).name(),turn instanceof Enum?((Enum<?>)turn).name():"",road,image);
        }
    }
}
