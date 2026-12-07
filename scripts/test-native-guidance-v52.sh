#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"
trap 'rm -rf "$D"' EXIT
P=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
mkdir -p "$D/android/os" "$D/android/text"
cat > "$D/android/os/SystemClock.java" <<'JAVA'
package android.os;
public class SystemClock {
 public static long now=1000;
 public static long elapsedRealtime(){return now;}
}
JAVA
cat > "$D/android/text/Spanned.java" <<'JAVA'
package android.text;
public interface Spanned extends CharSequence {}
JAVA
cat > "$D/jdb.java" <<'JAVA'
public class jdb {
 public wjl d = new wjl();
 public boolean l;
 private static jdb route;
 private static wjl held;
 public static Object scenario(String action) {
  switch(action) {
   case "partial": route=new jdb(); route.d.setLength(3); break;
   case "noChain": route=new jdb(); route.d.setLength(6); route.d.c.J=null; break;
   case "linked": route=new jdb(); route.d.setLength(6); route.d.b.k=null; break;
   case "advance": route.d.c=route.d.b.k[1]; break;
   case "missingProgress": held=route.d; route.d=null; break;
   case "restoreProgress": route.d=held; break;
   case "duplicate": route=new jdb(); route.d.setLength(6); route.d.b.k[1].g=0; break;
   case "other": route=new jdb(); route.d.setLength(6);route.d.c=new nby(0); break;
   case "reroute": route.l=true; break;
   case "arrival": route.d.r=true; break;
   default: route=new jdb(); route.d.setLength(6); break;
  }
  return route;
 }
}
JAVA
cat > "$D/wjl.java" <<'JAVA'
public class wjl {
 public nbm b=new nbm();
 public nby c;
 public int h=50;
 public boolean p=true,r;
 public void setLength(int length){
  b.k=new nby[length];
  for(int i=0;i<length;i++){
   nby step=b.k[i]=new nby(i);
   if(i>0){b.k[i-1].J=step;step.K=b.k[i-1];}
  }
  c=b.k[0];
 }
}
JAVA
cat > "$D/nbm.java" <<'JAVA'
public class nbm {public nby[] k;}
JAVA
cat > "$D/aemy.java" <<'JAVA'
public enum aemy {TURN,STRAIGHT}
JAVA
cat > "$D/ajcs.java" <<'JAVA'
public enum ajcs {SIDE_LEFT,SIDE_RIGHT}
JAVA
cat > "$D/nby.java" <<'JAVA'
public class nby {
 public aemy c=aemy.TURN;
 public ajcs d=ajcs.SIDE_RIGHT;
 public int g,j;
 public nby J,K;
 public String C="maneuver_turn_slight_right";
 public android.text.Spanned n;
 nby(int i){g=i;j=200*i;}
}
JAVA
cat > "$D/TestNativeRoute.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;
public class TestNativeRoute {
 static NatNativeGuidance.Snapshot load(String action)throws Exception {
  NatNativeGuidance.capture(Class.forName("jdb").getMethod("scenario",String.class).invoke(null,action));
  return NatNativeGuidance.fresh();
 }
 public static void main(String[] args)throws Exception {
  NatNativeGuidance.Snapshot a=load("noChain");
  assert a.current.type==NatManeuverType.SLIGHT_RIGHT;
  assert a.current.distanceFromCurrentLocation==50;
  assert a.current.distanceFromPreviousManeuver==null;
  assert a.upcoming.size()==4 && a.upcoming.get(3).sequenceIndex==4;
  assert a.upcoming.get(0).distanceFromPreviousManeuver==200;
  assert a.upcoming.get(0).distanceFromCurrentLocation==null;
  assert a.upcoming.get(0).dataSource.equals("Native active route array");
  NatNativeGuidance.Snapshot next=load("advance");
  assert next.current.sequenceIndex==1 && next.current.routeId==a.current.routeId;
  assert next.upcoming.get(0).sequenceIndex==2;
  NatNativeGuidance.capture(null);
  assert NatNativeGuidance.fresh()==null && NatNativeGuidance.recovering();
  assert load("missingProgress")==null && !NatNativeGuidance.verifiedIdle();
  assert NatNativeGuidance.routeVersion()==a.current.routeVersion;
  assert load("restoreProgress").current.routeVersion==a.current.routeVersion;
  assert load("missingProgress")==null;
  android.os.SystemClock.now+=8001;
  assert load("missingProgress")==null && NatNativeGuidance.verifiedIdle();
  assert !NatNativeGuidance.hasRouteIdentity();
  assert NatNativeGuidance.routeVersion()==a.current.routeVersion;
  android.os.SystemClock.now=1000;
  load("route");
  assert load("reroute")==null && NatNativeGuidance.rerouting();
  NatNativeGuidance.Snapshot rerouted=load("partial");
  assert !NatNativeGuidance.rerouting() && rerouted.upcoming.size()==2;
  assert rerouted.current.routeId!=a.current.routeId;
  assert load("arrival")==null;
  assert load("duplicate").upcoming.isEmpty();
  assert NatNativeGuidance.diagnostics(1000).contains("Duplicate Maneuver Count: 1");
  assert load("other").upcoming.isEmpty();
  assert load("linked").upcoming.get(0).dataSource.equals("CarNavUiState linked step");
  NatNativeGuidance.invalidateManeuvers();
  assert NatNativeGuidance.fresh()==null;
  load("route");
  android.os.SystemClock.now+=4001;
  assert NatNativeGuidance.fresh()==null;
  assert NatManeuverType.count(true,4,1)==1;
  assert NatManeuverType.count(true,4,0)==0;
  assert NatManeuverType.count(true,2,4)==2;
  assert NatManeuverType.count(false,4,4)==0;
  assert NatManeuverType.from("TURN","unknown","unknown")==NatManeuverType.UNKNOWN;
  System.out.println("PASS: route array without chain, genuine ordering and promotion, distance reference, partial/duplicate/stale/rerouting");
 }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$D" "$D"/*.java "$D"/android/*/*.java "$P"/Nat{NativeGuidance,ManeuverType,NavigationSummary,SignedSoc}.java
java -ea -cp "$D" app.morphe.extension.mapsautomotive.patches.TestNativeRoute
