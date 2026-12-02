package app.morphe.extension.mapsautomotive.patches;

final class NatRangeModelTest {
    private final NatRangeModel model=new NatRangeModel();
    private int odo=150000;
    private double kwh=80;
    private long elapsed=100000, wall=1700000000000L;

    private void sample(int unit,double used,double speed,boolean charging) {
        elapsed+=10000; wall+=10000; odo+=unit; kwh-=used;
        model.observe(new NatRangeModel.Reading(elapsed,wall,odo,kwh,70,speed),charging);
    }

    private static void near(double actual,double expected,double tolerance) {
        if(!(Math.abs(actual-expected)<tolerance))throw new AssertionError(actual+" expected "+expected);
    }

    public static void main(String[] args) {
        NatRangeModelTest t=new NatRangeModelTest();
        if(!"insufficient_data".equals(t.model.estimate(50,t.wall).confidence))throw new AssertionError();
        t.sample(0,0,0,false);
        for(int i=0;i<100;i++)t.sample(1,0.02,36,false);
        NatRangeModel.Estimate city=t.model.estimate(50,t.wall);
        near(city.consumption,20,.01);near(city.range,250,.05);
        if(!"learning".equals(city.confidence))throw new AssertionError();
        for(int i=0;i<100;i++){t.sample(1,.02,36,false);t.sample(0,.01,0,false);}
        double traffic=t.model.estimate(50,t.wall).consumption;
        if(!(traffic>city.consumption))throw new AssertionError("idle energy lost");
        for(int i=0;i<400;i++)t.sample(3,.045,108,false);
        NatRangeModel.Estimate highway=t.model.estimate(50,t.wall);
        near(highway.consumption,15,.05);
        if(!"estimated".equals(highway.confidence))throw new AssertionError();
        t.sample(0,-8,0,true);
        t.sample(0,0,0,false);
        t.sample(0,-2,0,false);
        NatRangeModel restored=new NatRangeModel();
        restored.restore(t.model.serialized(),t.wall);
        near(restored.estimate(50,t.wall).range,50*100/15.0,.1);
        near(restored.estimate(70,t.wall).range,70*100/15.0,.1);
        if(Double.isFinite(restored.estimate(70,t.wall+NatRangeModel.MAX_AGE+1).range))throw new AssertionError("expired history");
        System.out.println("PASS: city, idle/HVAC, highway, charging, restart, and expiration");
    }
}
