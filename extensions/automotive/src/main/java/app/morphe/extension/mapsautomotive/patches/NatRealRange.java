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
        Snapshot(long at,NatRangeModel.Estimate estimate) { this.at=at; this.estimate=estimate; }
        String label() {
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
        snapshot=NatRangeModel.valid(reading)?new Snapshot(sample.elapsed,MODEL.estimate(sample.energy,sample.wall)):null;
    }

    static Snapshot fresh() {
        Snapshot value=snapshot;
        return value!=null&&NatSplitMath.fresh(SystemClock.elapsedRealtime(),value.at,15000)?value:null;
    }
}
