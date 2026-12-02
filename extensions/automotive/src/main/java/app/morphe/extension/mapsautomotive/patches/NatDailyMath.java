package app.morphe.extension.mapsautomotive.patches;
final class NatDailyMath {
 private NatDailyMath(){}
 static double tariffInput(String text){
  if(text==null||!text.matches("[0-9]{1,3}(\\.[0-9]{1,2})?"))return Double.NaN;
  double value=Double.parseDouble(text);
  return validRate(value)?value:Double.NaN;
 }
 static boolean validRate(double x){return Double.isFinite(x)&&x>=0&&x<=100;}
 static double cost(double kwh,double rate){return Double.isFinite(kwh)&&kwh>=0&&validRate(rate)?kwh*rate:Double.NaN;}
 static double range(double energy,double rate){return Double.isFinite(energy)&&energy>=0&&Double.isFinite(rate)&&rate>0&&rate<=99.9?energy*100/rate:Double.NaN;}
 static double distance(int from,int to){return from>=0&&to>=from?(to-(long)from)/10.0:Double.NaN;}
 static double net(long dt,int oldWh,int wh,double oldSpeed,double speed,double km){
  if(dt<5000||dt>30000||oldWh<0||wh<0||!Double.isFinite(km)||km<0||km>250*dt/3600000.0+.2)return Double.NaN;
  // Some BYD firmware does not expose the optional speed/unit getter. A valid
  // odometer increment still proves movement, even when both speeds are absent.
  if(!moving(oldSpeed)&&!moving(speed)&&km<=0)return Double.NaN;
  double delta=((long)oldWh-wh)/1000.0;
  return Math.abs(delta*3600000/dt)<=250?delta:Double.NaN;
 }
 // Minimum stored energy to reach a selected reserve, ignoring charge losses.
 static double reserveEnergy(double capacity,double arrival,double reserve){
  if(!Double.isFinite(capacity)||capacity<=0||capacity>150||!Double.isFinite(arrival)||arrival>100||!Double.isFinite(reserve)||reserve<0||reserve>100)return Double.NaN;
  return capacity*Math.max(0,reserve-arrival)/100;
 }
 static double chargeMinutes(double kwh,double kw){return Double.isFinite(kwh)&&kwh>=0&&Double.isFinite(kw)&&kw>0&&kw<=350?kwh*60/kw:Double.NaN;}
 static double perKm(double cost,double coveredKm){return Double.isFinite(cost)&&cost>=0&&Double.isFinite(coveredKm)&&coveredKm>0?cost/coveredKm:Double.NaN;}
 static boolean moving(double s){return Double.isFinite(s)&&s>1&&s<=250;}
 static double forecastRate(double energy,double km){return Double.isFinite(energy)&&energy>=0&&Double.isFinite(km)&&km>0?energy*100/km:Double.NaN;}
}
