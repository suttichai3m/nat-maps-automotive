package app.morphe.extension.mapsautomotive.patches;
public class NatFieldTest {
 static int n;static void check(boolean b){if(!b)throw new AssertionError("case "+(n+1));n++;}
 public static void main(String[] a){
 check(NatFieldRules.range(582));check(!NatFieldRules.range(-1));check(!NatFieldRules.range(65535));check(!NatFieldRules.range(Double.NaN));
 check(Math.abs(NatFieldRules.psi(265)-38.435)<.02);check(Double.isNaN(NatFieldRules.psi(-1)));check(Double.isNaN(NatFieldRules.psi(4095)));
 check(NatFieldRules.hold(5000,0,1,1,88,88,9.5,9.6));check(!NatFieldRules.hold(5001,0,1,1,88,88,9.5,9.6));check(!NatFieldRules.hold(1000,0,2,1,88,88,9.5,9.6));check(!NatFieldRules.hold(1000,0,1,1,87,88,9.5,9.6));check(!NatFieldRules.hold(1000,0,1,1,88,88,7.6,9.6));check(!NatFieldRules.hold(1000,0,-1,-1,88,88,9.5,9.6));
 check(NatFieldRules.packKw(40000000)==-40);check(NatFieldRules.packKw(-65000000)==65);check(Double.isNaN(NatFieldRules.packKw(Double.NaN)));
 System.out.println("PASS "+n+" field telemetry rules");
 }
}
