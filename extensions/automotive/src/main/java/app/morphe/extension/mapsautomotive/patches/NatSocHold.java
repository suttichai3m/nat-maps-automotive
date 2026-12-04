package app.morphe.extension.mapsautomotive.patches;

/** Current SOC may be retained for display, with its original age and provenance. */
final class NatSocHold {
    static final long SDK_SOC_FRESH_MS=15_000;
    static final long FAST_SOC_FRESH_MS=1_800;
    static final class Value {
        final int percent;
        final long sampleElapsed,sampleWall;
        final String source;
        final boolean live;
        Value(int percent,long elapsed,long wall,String source,boolean live){
            this.percent=percent;sampleElapsed=elapsed;sampleWall=wall;this.source=source;this.live=live;
        }
    }
    private Value last;
    private long invalidAt=-1,expires=-1;

    void observe(double percent,long elapsed,long wall,String source,long ageLimit) {
        if(elapsed<0 || (last!=null&&elapsed<last.sampleElapsed))return;
        Integer valid=NatSplitMath.current(percent);
        if(valid==null){invalidAt=Math.max(invalidAt,elapsed);return;}
        if(last!=null&&elapsed==last.sampleElapsed)return;
        last=new Value(valid,elapsed,wall,source,true);
        expires=elapsed+ageLimit;
    }

    Value read(long elapsed,boolean paused){
        if(last==null || elapsed<last.sampleElapsed)return null;
        if(!paused&&invalidAt<last.sampleElapsed&&elapsed<=expires)return last;
        return new Value(last.percent,last.sampleElapsed,last.sampleWall,last.source,false);
    }
}
