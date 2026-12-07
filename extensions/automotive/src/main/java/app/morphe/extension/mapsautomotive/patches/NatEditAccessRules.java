package app.morphe.extension.mapsautomotive.patches;

/**
 * V5.5.5 SI (Claude): NAT adds no parking rule of its own. A real OEM driving restriction still wins
 * (CarUxRestrictions says distraction optimization is required); everything else may be edited, also while
 * driving, as the owner asked. A true Android Automotive head unit must still answer before editing.
 * gear and moving stay in the signature for diagnostics and older callers; they no longer block.
 */
final class NatEditAccessRules {
    enum Oem { UNAVAILABLE, PENDING, ALLOWED, RESTRICTED, NO_FRAMEWORK }
    enum Decision { ALLOW, WAIT, OEM_RESTRICTED, OEM_UNAVAILABLE, LEGACY_PARK_REQUIRED }
    private NatEditAccessRules(){}
    static Decision decide(Oem oem,boolean aaos,boolean byd,boolean carMode,String gear,boolean moving){
        if(oem==Oem.RESTRICTED)return Decision.OEM_RESTRICTED;
        if(oem==Oem.ALLOWED)return Decision.ALLOW;
        if(aaos){
            if(oem==Oem.PENDING)return Decision.WAIT;
            return Decision.OEM_UNAVAILABLE;
        }
        // BYD DiLink and other phone-based head units: no OEM UX service, or one that never answers.
        return Decision.ALLOW;
    }
}
