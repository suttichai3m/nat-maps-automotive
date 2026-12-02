package app.morphe.extension.mapsautomotive.patches;
public final class NatSignalTest{
 static int n;static void check(boolean x){if(!x)throw new AssertionError("case "+(n+1));n++;}
 public static void main(String[] args){
  check(NatSignalRules.parked(0,1000,0));check(!NatSignalRules.parked(-1,1000,0));check(!NatSignalRules.parked(2,1000,0));check(!NatSignalRules.parked(0,1801,0));check(!NatSignalRules.parked(Double.NaN,0,0));
  check(!NatSignalRules.normalSignal(Integer.MIN_VALUE,Integer.MIN_VALUE));check(NatSignalRules.normalSignal(1,1));check(!NatSignalRules.normalSignal(2,1));
  check(NatSignalRules.tireStatus(1,1,1,true,38.4).equals("CANDIDATE_PSI_COMPARE_CLUSTER"));check(NatSignalRules.tireStatus(1,0,1,true,38.4).equals("SIGNAL_NOT_VERIFIED"));check(NatSignalRules.tireStatus(1,0,1,false,38.4).equals("UNCONFIRMED_NO_SIGNAL_API"));check(NatSignalRules.tireStatus(1,1,1,true,Double.NaN).equals("PRESSURE_UNAVAILABLE_OR_INVALID"));
  check(NatSignalRules.powerStatus(-40,1000,0,true).equals("SDK_VALUE_COMPARE_CLUSTER"));check(NatSignalRules.powerStatus(65,1000,0,true).equals("SDK_VALUE_COMPARE_CLUSTER"));check(NatSignalRules.powerStatus(0,1000,0,true).equals("SDK_VALUE_COMPARE_CLUSTER"));check(NatSignalRules.powerStatus(-40,1801,0,true).equals("STALE"));check(NatSignalRules.powerStatus(3095,1000,0,false).equals("INVALID_OR_UNAVAILABLE"));check(NatSignalRules.powerStatus(0,1000,-1,false).equals("NO_SAMPLE"));
  check(NatSignalRules.within(1799999,0,1799));check(!NatSignalRules.within(1800000,0,1799));check(!NatSignalRules.within(1000,0,1800));check(!NatSignalRules.within(0,1,0));check(NatSignalRules.due(1000,0));check(!NatSignalRules.due(999,0));check(!NatSignalRules.due(0,1));check(NatSignalRules.due(0,-1));
  System.out.println("PASS "+n+" signal validation and bounded recording rules");
 }
}
