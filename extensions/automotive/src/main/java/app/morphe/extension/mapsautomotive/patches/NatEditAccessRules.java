package app.morphe.extension.mapsautomotive.patches;

final class NatEditAccessRules {
    enum Oem { UNAVAILABLE, PENDING, ALLOWED, RESTRICTED, NO_FRAMEWORK }
    enum Decision { ALLOW, WAIT, OEM_RESTRICTED, OEM_UNAVAILABLE, LEGACY_PARK_REQUIRED }
    private NatEditAccessRules(){}
    static Decision decide(Oem oem,boolean aaos,boolean byd,boolean carMode,String gear,boolean moving){
        if(oem==Oem.RESTRICTED)return Decision.OEM_RESTRICTED;
        if(oem==Oem.ALLOWED)return Decision.ALLOW;
        if(oem==Oem.PENDING)return Decision.WAIT;
        if(aaos||oem!=Oem.NO_FRAMEWORK)return Decision.OEM_UNAVAILABLE;
        if(byd)return "P".equals(gear)&&!moving?Decision.ALLOW:Decision.LEGACY_PARK_REQUIRED;
        return carMode?Decision.OEM_UNAVAILABLE:Decision.ALLOW;
    }
}
