package app.morphe.extension.mapsautomotive.patches;

final class NatOtaGateTest {
    private static void expect(NatOtaGate.Decision expected,String gear,Double speed,NatOtaGate.Navigation navigation){
        if(NatOtaGate.evaluate(gear,speed,navigation)!=expected)throw new AssertionError(expected.toString());
    }

    public static void main(String[] args){
        var idle=NatOtaGate.Navigation.IDLE;
        expect(NatOtaGate.Decision.READY,"P",0.0,idle);
        expect(NatOtaGate.Decision.VEHICLE_DATA_STALE,null,0.0,idle);
        expect(NatOtaGate.Decision.VEHICLE_DATA_STALE,"P",null,idle);
        expect(NatOtaGate.Decision.VEHICLE_DATA_STALE,"P",Double.NaN,idle);
        expect(NatOtaGate.Decision.VEHICLE_DATA_STALE,"—",0.0,idle);
        expect(NatOtaGate.Decision.VEHICLE_MOVING,"P",0.1,idle);
        expect(NatOtaGate.Decision.NOT_PARKED,"D",0.0,idle);
        expect(NatOtaGate.Decision.NAVIGATION_UNKNOWN,"P",0.0,null);
        expect(NatOtaGate.Decision.NAVIGATION_UNKNOWN,"P",0.0,NatOtaGate.Navigation.UNKNOWN);
        for(var status:new NatOtaGate.Navigation[]{NatOtaGate.Navigation.ACTIVE,NatOtaGate.Navigation.ROUTE_PREVIEW,NatOtaGate.Navigation.STARTING,NatOtaGate.Navigation.STOPPING})
            expect(NatOtaGate.Decision.NAVIGATION_BUSY,"P",0.0,status);
        if(!NatOtaGate.newer(11,10)||NatOtaGate.newer(10,10)||NatOtaGate.newer(9,10)||NatOtaGate.newer(11,-1))
            throw new AssertionError("version gate");
        for(var status:NatOtaGate.Navigation.values()){
            var allowed=NatOtaGate.authorized("P",0.0,status,100,200);
            boolean expected=status==NatOtaGate.Navigation.IDLE||status==NatOtaGate.Navigation.UNKNOWN;
            if(NatOtaGate.allowsInstall(allowed)!=expected)throw new AssertionError(status);
        }
        var unknown=NatOtaGate.Navigation.UNKNOWN;
        if(NatOtaGate.authorized("P",0.0,unknown,100,200)!=NatOtaGate.Decision.MANUALLY_CONFIRMED_PARKED
          ||NatOtaGate.allowsInstall(NatOtaGate.authorized("P",0.0,unknown,200,200))
          ||NatOtaGate.allowsInstall(NatOtaGate.authorized("D",0.0,unknown,100,200))
          ||NatOtaGate.allowsInstall(NatOtaGate.authorized("P",0.01,unknown,100,200))
          ||NatOtaGate.allowsInstall(NatOtaGate.authorized("P",null,unknown,100,200)))
            throw new AssertionError("manual grant expiration or invalidation");
        System.out.println("PASS OTA safety, manual authorization, expiration and version checks");
    }
}
