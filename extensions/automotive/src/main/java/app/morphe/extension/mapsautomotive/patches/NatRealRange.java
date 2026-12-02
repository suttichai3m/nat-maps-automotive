package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

final class NatRealRange {
    private static final NatRangeModel MODEL=new NatRangeModel();
    private static boolean loaded;
    private static volatile Snapshot snapshot;

    static final class Snapshot {
        final long at;
        final NatRangeModel.Estimate estimate;
        final boolean legacy;
        Snapshot(long at,NatRangeModel.Estimate estimate,boolean legacy) {
            this.at=at; this.estimate=estimate; this.legacy=legacy;
        }
        String label() {
            if(legacy)return "Learning · ประวัติเดิม";
            switch(estimate.confidence) {
                case "estimated": return "Estimated";
                case "learning": return "Learning";
                default: return "Insufficient Data";
            }
        }
    }

    static synchronized void observe(Context context,BydEnergyReader.Sample sample) {
        SharedPreferences prefs=context.getSharedPreferences("nat_measured_range_v1",0);
        if(!loaded) {
            MODEL.restore(prefs.getString("segments",""),sample.wall);
            loaded=true;
        }
        NatRangeModel.Reading reading=new NatRangeModel.Reading(sample.elapsed,sample.wall,sample.mileage,
                sample.energy,sample.soc,sample.speedKmh);
        if(MODEL.observe(reading,NatV36Daily.manualChargeActive(context))) {
            prefs.edit().putString("segments",MODEL.serialized()).apply();
        }
        if(!NatRangeModel.valid(reading)){snapshot=null;return;}
        NatRangeModel.Estimate current=MODEL.estimate(sample.energy,sample.wall);
        boolean legacy=false;
        if(!Double.isFinite(current.consumption)){
            double learned=legacyConsumption(context,sample.speedKmh);
            if(Double.isFinite(learned)){
                current=new NatRangeModel.Estimate(NatDailyMath.range(sample.energy,learned),learned,"learning");
                legacy=true;
            }
        }
        snapshot=new Snapshot(sample.elapsed,current,legacy);
    }

    private static double legacyConsumption(Context context,double speed) {
        int band=NatEvPlanRules.band(speed,speed);
        double preferred=NatEvLearning.rate(context,band);
        if(Double.isFinite(preferred)&&preferred>=5&&preferred<=80)return preferred;
        double sum=0;
        int count=0;
        for(int i=0;i<3;i++){
            double rate=NatEvLearning.rate(context,i);
            if(Double.isFinite(rate)&&rate>=5&&rate<=80){sum+=rate;count++;}
        }
        return count>0?sum/count:Double.NaN;
    }
    static Snapshot fresh() {
        Snapshot value=snapshot;
        return value!=null&&NatSplitMath.fresh(SystemClock.elapsedRealtime(),value.at,15000)?value:null;
    }
}
