package app.morphe.extension.mapsautomotive.patches;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Locale;

/** Distance-weighted history from contiguous, measured BMS/ODO intervals. */
final class NatRangeModel {
    static final long MAX_AGE = 90L * 86_400_000;
    private final ArrayDeque<Segment> history = new ArrayDeque<>();
    private Reading previous;
    private double distance, used, movingKm, movingHours;
    private double recentSpeed = Double.NaN;

    static final class Reading {
        final long elapsed, wall;
        final int odo;
        final double energy, soc, speed;
        Reading(long elapsed,long wall,int odo,double energy,double soc,double speed) {
            this.elapsed=elapsed; this.wall=wall; this.odo=odo; this.energy=energy; this.soc=soc; this.speed=speed;
        }
    }

    private static final class Segment {
        final long wall;
        final double km, kwh;
        final int band;
        Segment(long wall,double km,double kwh,int band) {
            this.wall=wall; this.km=km; this.kwh=kwh; this.band=band;
        }
    }

    static final class Estimate {
        final double range, consumption;
        final String confidence;
        Estimate(double range,double consumption,String confidence) {
            this.range=range; this.consumption=consumption; this.confidence=confidence;
        }
    }

    boolean observe(Reading next, boolean charging) {
        Reading old=previous;
        previous=charging || !valid(next) ? null : next;
        if(old==null || previous==null) { resetSegment(); return false; }
        long dt=next.elapsed-old.elapsed;
        double km=NatDailyMath.distance(old.odo,next.odo);
        double delta=old.energy-next.energy;
        boolean moving=km>0 || NatDailyMath.moving(old.speed) || NatDailyMath.moving(next.speed);
        // Stationary energy gain is charge or a BMS correction. Keep the completed history only.
        if(dt<1000 || dt>30_000 || next.wall<old.wall || !Double.isFinite(km)
                || km>250*dt/3_600_000.0+0.15 || Math.abs(delta)>0.11+250*dt/3_600_000.0
                || (!moving && (delta < -0.001 || next.soc>old.soc))) {
            resetSegment();
            return false;
        }
        if(!moving && distance==0) return false;
        distance+=km;
        used+=delta; // Includes stationary HVAC use inside a measured driving segment and on-road regen.
        if(moving) {
            movingKm+=km;
            movingHours+=dt/3_600_000.0;
        }
        if(distance<2) return false;
        double avg=movingHours>0?movingKm/movingHours:Double.NaN;
        recentSpeed=avg;
        int band=band(avg);
        double rate=used*100/distance;
        // Keep low/negative net downhill segments. Apply a plausibility bound to each complete window later.
        boolean accepted=rate>=-45&&rate<=100;
        if(accepted) {
            history.addLast(new Segment(next.wall,distance,used,band));
            prune(next.wall);
        } else {
            // Do not bridge a rejected segment into a future segment.
            recentSpeed=Double.NaN;
        }
        distance=used=movingKm=movingHours=0;
        return accepted;
    }

    private void resetSegment() {
        distance=used=movingKm=movingHours=0;
        recentSpeed=Double.NaN;
    }

    static boolean valid(Reading value) {
        return value!=null&&value.odo>0&&value.energy>0&&value.energy<150&&value.soc>=0&&value.soc<=100;
    }

    private static int band(double speed) {
        return !Double.isFinite(speed)?-1:speed<45?0:speed<80?1:2;
    }

    private void prune(long now) {
        while(!history.isEmpty() && (history.size()>150 || now<history.peekFirst().wall
                || now-history.peekFirst().wall>MAX_AGE)) history.removeFirst();
    }

    Estimate estimate(double energy,long now) {
        prune(now);
        double km=0;
        for(Segment segment:history) km+=segment.km;
        if(km<10) return new Estimate(Double.NaN,Double.NaN,km>0?"learning":"insufficient_data");
        double sum=0, weight=0;
        int[] windows={10,50,100};
        double[] weights={0.50,0.30,0.20};
        for(int i=0;i<windows.length;i++) {
            double rate=rate(windows[i],-1);
            if(Double.isFinite(rate)){sum+=weights[i]*rate;weight+=weights[i];}
        }
        if(weight==0) return new Estimate(Double.NaN,Double.NaN,"learning");
        double consumption=sum/weight;
        int current=band(recentSpeed);
        double matching=current<0?Double.NaN:rate(10,current);
        if(Double.isFinite(matching)) consumption=0.75*consumption+0.25*matching;
        double range=NatDailyMath.range(energy,consumption);
        return new Estimate(range,consumption,km<50?"learning":"estimated");
    }

    private double rate(double target,int band) {
        double km=0, energy=0;
        for(Iterator<Segment> it=history.descendingIterator();it.hasNext()&&km<target-1e-8;) {
            Segment segment=it.next();
            if(band!=-1&&segment.band!=band) continue;
            double take=Math.min(target-km,segment.km);
            km+=take;
            energy+=segment.kwh*take/segment.km;
        }
        double rate=energy*100/km;
        return km>=target-1e-8&&rate>=5&&rate<=80?rate:Double.NaN;
    }

    String serialized() {
        StringBuilder result=new StringBuilder();
        for(Segment segment:history){
            result.append(String.format(Locale.ROOT,"%d,%.4f,%.5f,%d;",segment.wall,segment.km,segment.kwh,segment.band));
        }
        return result.toString();
    }

    void restore(String encoded,long now) {
        for(String line:encoded.split(";",151)) {
            String[] fields=line.split(",");
            if(fields.length!=4) continue;
            try {
                long wall=Long.parseLong(fields[0]);
                double km=Double.parseDouble(fields[1]),kwh=Double.parseDouble(fields[2]);
                int band=Integer.parseInt(fields[3]);
                if(wall>now||now-wall>MAX_AGE||!(km>=2&&km<=5)||!(kwh>=-0.45*km-1e-4&&kwh<=km+1e-4)
                        ||band < -1||band>2||(!history.isEmpty()&&wall<history.peekLast().wall)) continue;
                history.addLast(new Segment(wall,km,kwh,band));
            } catch(NumberFormatException invalid) { /* Skip a corrupt entry. */ }
        }
        prune(now);
    }
}
