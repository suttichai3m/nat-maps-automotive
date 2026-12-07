package app.morphe.extension.mapsautomotive.patches;

import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Read-only snapshot of the active CarNavUiState in Maps Automotive 26.10.120003.E. */
public final class NatNativeGuidance {
    private static volatile Snapshot latest;
    private static volatile long reroutingAt = -1;
    private static volatile long idleAt = -1, progressAt = -1;
    /** V5.5.5 SI (Claude): when the current run of "no route" began; -1 while a route is present. */
    private static volatile long idleSince = -1;
    static final long ROUTE_ENDED_MS = 20_000;
    /** No native route for 20 s straight: navigation was cancelled or ended. A short gap (GPS, restart) is not. */
    static boolean routeEnded() {
        long since = idleSince, now = SystemClock.elapsedRealtime();
        return since >= 0 && verifiedIdle() && now - since >= ROUTE_ENDED_MS;
    }

    static boolean verifiedIdle() {
        long age = SystemClock.elapsedRealtime() - idleAt;
        return idleAt >= 0 && age >= 0 && age <= 4000;
    }

    static boolean rerouting() {
        long age = SystemClock.elapsedRealtime() - reroutingAt;
        return reroutingAt >= 0 && age >= 0 && age <= 4000;
    }
    private static volatile Bindings bindings;
    private static volatile WeakReference<Object> routeIdentity = new WeakReference<>(null);
    private static volatile long routeVersion;
    static long routeVersion(){return routeVersion;}
    private static volatile boolean routePresent;
    private static volatile boolean confirmedEnd;
    static boolean hasRouteIdentity(){return routePresent&&routeIdentity.get()!=null;}
    static boolean confirmedEnd(){return confirmedEnd;}
    static boolean freshRouteProgress(long now){long at=progressAt;return at>=0&&now>=at&&now-at<=8_000;}
    private static long hookCalls;
    private static int routeEntries,chainCount,rejected,duplicates;
    private static String bindingStatus="WAITING",reason="No native update";
    private static long nativeAt=-1;
    private NatNativeGuidance() {}

    static final class Maneuver {
        final int meters,distanceMeters;
        final String kind, side, road, icon;
        final long routeId,routeVersion,timestamp;
        final String legId=null,roundaboutExit=null;
        final int sequenceIndex;
        final String maneuverId,exitNumber,laneInformation,dataSource,instruction,direction,streetName;
        final Integer distanceFromCurrentLocation,distanceFromPreviousManeuver;
        final String confidence="VERIFIED_NATIVE",validationStatus="VALIDATED";
        final DistanceReference distanceReference;
        final NatManeuverType type;
        Maneuver(int meters,String kind,String side,String road,String icon,long version,
                 int sequenceIndex,DistanceReference reference,long at,String source) {
            this.meters=this.distanceMeters=meters; this.kind=kind; this.side=side; this.road=road; this.icon=icon;
            // Session-scoped route generation. Maps does not expose a stable public route ID here.
            this.routeId=this.routeVersion=version;
            this.maneuverId=version+":"+sequenceIndex;this.sequenceIndex=sequenceIndex;
            this.distanceReference=reference;this.timestamp=at;
            this.distanceFromCurrentLocation=reference==DistanceReference.FROM_CURRENT_LOCATION?meters:null;
            this.distanceFromPreviousManeuver=reference==DistanceReference.FROM_PREVIOUS_MANEUVER?meters:null;
            this.dataSource=source;
            this.direction=side.isEmpty()?"UNKNOWN":side;
            this.streetName=road.isEmpty()?null:road;
            this.instruction=null;
            this.exitNumber=null;this.laneInformation=null;
            this.type=NatManeuverType.from(kind,icon,side);
        }
        String distance() {
            if(meters<0) return "—";
            return meters<1000
                    ? meters+" ม." : String.format(Locale.ROOT,"%.1f กม.",meters/1000.0);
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
    enum DistanceReference { FROM_CURRENT_LOCATION, FROM_PREVIOUS_MANEUVER, UNKNOWN }

    static final class Snapshot {
        final long at;
        final Maneuver current;
        final List<Maneuver> upcoming;
        Snapshot(Maneuver current,List<Maneuver> upcoming) {
            this.at=current.timestamp;this.current=current;
            this.upcoming=Collections.unmodifiableList(new ArrayList<>(upcoming));
        }
    }

    /** Called after the native UI model is built, before the native views are bound. */
    public static synchronized void capture(Object model) {
        hookCalls++;
        routeEntries=chainCount=rejected=duplicates=0;
        nativeAt=SystemClock.elapsedRealtime();
        if (model == null) {
            latest = null;
            idleAt = -1; idleSince = -1;
            reason = "Native callback did not include a model";
            return;
        }
        if(!"jdb".equals(model.getClass().getName())) {
            bindingStatus="INCOMPATIBLE";invalidate();reason="Unexpected CarNavUiState class";return;
        }
        try {
            Bindings b=bindings;
            if(b==null) bindings=b=new Bindings(model.getClass());
            bindingStatus=b.routeSteps==null?"CHAIN ONLY":"ROUTE ARRAY + CHAIN";
            Object progress=b.progress.get(model);
            boolean rerouting = b.rerouting.getBoolean(model);
            long now = SystemClock.elapsedRealtime();
            reroutingAt = rerouting ? now : -1;
            idleAt = -1; idleSince = -1;
            if (rerouting || (progress != null && b.arrived.getBoolean(progress))) {
                invalidateManeuvers();
                confirmedEnd = !rerouting;
                reason = rerouting ? "REROUTING" : "Native arrival confirmed";
                return;
            }
            if (progress == null) {
                // One incomplete model is insufficient evidence that an active route ended.
                if (hasRouteIdentity() && freshRouteProgress(now)) {
                    latest = null;
                    reason = "Native progress temporarily missing";
                } else {
                    latest = null;
                    routePresent = false;
                    progressAt = -1;
                    idleAt = now; if (idleSince < 0) idleSince = now;
                    reason = "No on-route native progress";
                }
                return;
            }
            Object route=b.route.get(progress);
            if (route == null) {
                latest = null;
                routePresent = false;
                reason = "Native model temporarily missing route identity";
                return;
            }
            if(routeIdentity.get()!=route) {
                routeIdentity=new WeakReference<>(route);
                routeVersion++;
            }
            routePresent=true;
            confirmedEnd=false;
            boolean onRoute=b.onRoute.getBoolean(progress);
            progressAt=onRoute?now:-1;
            Object step=b.current.get(progress);
            if(step==null||!onRoute){
                latest=null;reason="Current maneuver temporarily unavailable";return;
            }
            Maneuver current=b.read(step,b.meters.getInt(progress),routeVersion,DistanceReference.FROM_CURRENT_LOCATION,now,"CarNavUiState progress");
            if(current==null){latest=null;rejected++;reason="Invalid primary distance or type";return;}
            reason="";
            Object[] steps=b.routeSteps==null?null:(Object[])b.routeSteps.get(route);
            routeEntries=steps==null?0:steps.length;
            List<Maneuver> future=upcoming(b,steps,step,now);
            if(future.size()<4&&reason.isEmpty())reason="Fewer than four verified upcoming maneuvers";
            latest=new Snapshot(current,future);
        } catch(ReflectiveOperationException|RuntimeException incompatible) {
            bindingStatus="READ ERROR";
            invalidate();reason=incompatible.getClass().getSimpleName() + ": " + safeDetail(incompatible);
        }
    }

    private static List<Maneuver> upcoming(Bindings b,Object[] steps,Object current,long now)
            throws ReflectiveOperationException {
        List<Maneuver> future=new ArrayList<>(4);
        int number=b.number.getInt(current);
        int arrayPosition=-1;
        if(steps!=null) {
            // Require identity membership. An index match alone can join an old route to a new route.
            if(number>=0&&number<steps.length&&steps[number]==current)arrayPosition=number;
            else for(int i=0;i<steps.length;i++) if(steps[i]==current){arrayPosition=i;break;}
            if(arrayPosition<0){rejected++;reason="Current step not in the active route array";return future;}
        }
        Object step=current;
        for(int i=0;i<4;i++){
            boolean fromArray=arrayPosition>=0;
            int position=arrayPosition+i+1;
            Object next=fromArray?(position<steps.length?steps[position]:null):b.next.get(step);
            if(next==null)break;
            if(!fromArray && b.previous.get(next)!=step){rejected++;reason="Unlinked next maneuver";break;}
            if(!fromArray)chainCount++;
            int nextNumber=b.number.getInt(next);
            if(nextNumber==number){duplicates++;reason="Duplicate native sequence index";break;}
            if(nextNumber<number){rejected++;reason="Non-monotonic native sequence";break;}
            Maneuver nextTurn=b.read(next,b.segmentMeters.getInt(next),routeVersion,
                    DistanceReference.FROM_PREVIOUS_MANEUVER,now,fromArray?"Native active route array":"CarNavUiState linked step");
            if(nextTurn==null){rejected++;reason="Invalid upcoming distance or type";break;}
            future.add(nextTurn);
            step=next;number=nextNumber;
        }
        return future;
    }

    private static String safeDetail(Exception e) {
        return e instanceof NoSuchFieldException ? e.getMessage() : "Native read unavailable";
    }

    static synchronized String diagnostics(long now) {
        Snapshot s=fresh();
        int validated=s==null?0:1+s.upcoming.size();
        long age=nativeAt<0?-1:now-nativeAt;
        return "Native Hook Call Count: "+hookCalls+"\nNative Binding Status: "+bindingStatus
                +"\nNative Maneuver Count: "+routeEntries+"\nNative Chain Length read: "+chainCount
                +"\nValidated Maneuver Count: "+validated+"\nFiltered Maneuver Count: "+(rejected+duplicates)
                +"\nRejected Maneuver Count: "+rejected+"\nDuplicate Maneuver Count: "+duplicates
                +"\nMerged Maneuver Count: 0"
                +"\nCurrent Route ID / Version: "+(s==null?"N/A":s.current.routeId+" / "+s.current.routeVersion)
                +"\nCurrent Maneuver Index: "+(s==null?"N/A":s.current.sequenceIndex)
                +"\nUpcoming Maneuver Count: "+(s==null?0:s.upcoming.size())
                +"\nData Source: "+(s==null?"N/A":s.upcoming.isEmpty()?s.current.dataSource:s.upcoming.get(0).dataSource)
                +"\nLast Native Update (elapsed ms): "+nativeAt+"\nSnapshot Age (ms): "+(s==null?"N/A":Math.max(0,now-s.at))
                +"\nGuidance Status: "+(s!=null?"LIVE":recovering()?"RECOVERING":"UNAVAILABLE")
                +"\nLast Hook Age (ms): "+age+"\nReroute Status: "+rerouting()+"\nData Rejection Reason: "
                +(s==null&&age>4000?"Snapshot expired":reason.isEmpty()?"—":reason)
                +"\nMissing Field Information: leg ID, exit number, roundabout exit, lane data";
    }

    static boolean recovering() {
        return rerouting() || (hasRouteIdentity() && freshRouteProgress(SystemClock.elapsedRealtime()) && fresh() == null);
    }

    static Snapshot fresh() {
        Snapshot value=latest;
        if(value==null)return null;
        long age=SystemClock.elapsedRealtime()-value.at;
        return age>=0&&age<=4000?value:null;
    }

    static synchronized void invalidateManeuvers() {
        if(latest!=null||routeIdentity.get()!=null)routeVersion++;
        latest=null;routeIdentity.clear();routePresent=false;progressAt=-1;reason="Waiting for a fresh Native Maps route";
    }
    static synchronized void invalidateForGps(){latest=null;progressAt=-1;reason="Waiting for native guidance after GPS change";}
    static synchronized void invalidate() { routeVersion++;invalidateManeuvers();idleAt=-1;idleSince=-1;reroutingAt=-1; }

    private static final class Bindings {
        final Field progress,rerouting,route,routeSteps,current,onRoute,arrived,meters,next,previous,number,segmentMeters,kind,side,text,icon;
        Bindings(Class<?> model) throws ReflectiveOperationException {
            progress=field(model,"d","wjl");
            rerouting=field(model,"l","boolean");
            Class<?> p=progress.getType();
            route=field(p,"b","nbm");current=field(p,"c","nby");meters=field(p,"h","int");
            routeSteps=optionalField(route.getType(),"k","[Lnby;");
            onRoute=field(p,"p","boolean");arrived=field(p,"r","boolean");
            Class<?> step=current.getType();
            next=field(step,"J","nby");previous=field(step,"K","nby");
            number=field(step,"g","int");segmentMeters=field(step,"j","int");
            kind=field(step,"c","aemy");side=field(step,"d","ajcs");
            text=field(step,"n","android.text.Spanned");
            icon=field(step,"C","java.lang.String");
        }
        private static Field optionalField(Class<?> cls,String name,String expected) {
            try { return field(cls,name,expected); } catch(NoSuchFieldException missing) { return null; }
        }
        private static Field field(Class<?> cls,String name,String expected) throws NoSuchFieldException {
            Field value=cls.getField(name);
            if(!expected.equals(value.getType().getName()))throw new NoSuchFieldException(name);
            return value;
        }
        Maneuver read(Object step,int meters,long version,DistanceReference reference,long at,String source) throws ReflectiveOperationException {
            Object mode=kind.get(step), turn=side.get(step);
            if(!(mode instanceof Enum)||meters<0||meters>2_000_000)return null;
            String road=NatNavigationSummary.normalize((CharSequence)text.get(step));
            if(road.length()>160)road=road.substring(0,160);
            String image=(String)icon.get(step);
            return new Maneuver(meters,((Enum<?>)mode).name(),turn instanceof Enum?((Enum<?>)turn).name():"",road,image,
                    version,number.getInt(step),reference,at,source);
        }
    }
}
