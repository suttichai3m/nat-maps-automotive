package app.morphe.extension.mapsautomotive.patches;
final class NatFieldRules {
 static boolean range(double km){return Double.isFinite(km)&&km>=0&&km<=1500;}
 static double psi(double kpa){double v=kpa/6.894757293;return Double.isFinite(v)&&v>0&&v<=100?v:Double.NaN;}
 static boolean fresh(long now,long at,long limit){return at>=0&&now>=at&&now-at<=limit;}
 static boolean hold(long now,long at,long session,long oldSession,int soc,int oldSoc,double km,double oldKm){
  return session>=0&&session==oldSession&&fresh(now,at,5000)&&soc==oldSoc&&Double.isFinite(km)&&Double.isFinite(oldKm)&&km>0&&Math.abs(km-oldKm)<=.2;
 }
 static double packKw(double mw){double kw=-mw/1000000.0;return Double.isFinite(kw)&&kw>=-350&&kw<=350?kw:Double.NaN;}
}
