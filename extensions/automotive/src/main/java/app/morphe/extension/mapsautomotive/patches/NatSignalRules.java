package app.morphe.extension.mapsautomotive.patches;
/** Validation is structural only. Calibration against the actual cluster is separate. */
final class NatSignalRules {
 static final long LIMIT_MS=30*60*1000L, INTERVAL_MS=1000;
 static final int MAX_ROWS=1800;
 static boolean bounded(double x,double min,double max){return Double.isFinite(x)&&x>=min&&x<=max;}
 static boolean fresh(long now,long at,long max){return at>=0&&now>=at&&now-at<=max;}
 static boolean parked(double speed,long now,long at){return bounded(speed,0,1)&&fresh(now,at,1800);}
 static boolean normalSignal(int state,int normal){return normal!=Integer.MIN_VALUE&&state==normal;}
 static String tireStatus(int area,int state,int normal,boolean signalApi,double psi){
  if(area==Integer.MIN_VALUE)return "AREA_UNAVAILABLE";
  if(!bounded(psi,15,90))return "PRESSURE_UNAVAILABLE_OR_INVALID";
  if(!signalApi)return "UNCONFIRMED_NO_SIGNAL_API";
  if(!normalSignal(state,normal))return "SIGNAL_NOT_VERIFIED";
  return "CANDIDATE_PSI_COMPARE_CLUSTER";
 }
 static String powerStatus(double raw,long now,long at,boolean live){
  if(at<0)return "NO_SAMPLE";
  if(!NatDrivePowerRules.valid(raw))return "INVALID_OR_UNAVAILABLE";
  if(!fresh(now,at,1800))return "STALE";
  return live?"SDK_VALUE_COMPARE_CLUSTER":"READ_UNAVAILABLE";
 }
 static boolean within(long now,long start,int count){return count>=0&&count<MAX_ROWS&&start>=0&&now>=start&&now-start<LIMIT_MS;}
 static boolean due(long now,long last){return last<0||now>=last&&now-last>=INTERVAL_MS;}
}
