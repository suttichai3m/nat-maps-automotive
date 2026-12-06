package app.morphe.extension.mapsautomotive.patches;

/** Verifies a final forecast independently of the intermediate SOC shown by Maps. */
final class NatRouteBattery {
    private NatRouteBattery(){}

    static Integer finalSoc(long uiSession,long forecastSession,long uiVersion,long forecastVersion,
                            long activeVersion,boolean pending,int finalSoc){
        return !pending&&uiSession>=0&&uiSession==forecastSession&&uiVersion==forecastVersion
                &&uiVersion==activeVersion&&NatSplitMath.validSoc(finalSoc)?finalSoc:null;
    }
    enum Source { NATIVE_MAPS, NAT_ESTIMATED, STALE, UNAVAILABLE }

    static final class Reading {
        final Integer percent;
        final Source source;
        final long routeVersion, at;
        Reading(Integer percent,Source source,long routeVersion,long at){
            this.percent=percent;this.source=source;this.routeVersion=routeVersion;this.at=at;
        }
    }

    static Reading resolve(long activeVersion, boolean blocked, boolean held, long nativeVersion, long at,
                           Integer nativeSoc, boolean explicitlyFinal, boolean matchesFinal, boolean matchesStop,
                           Integer estimate) {
        if(!blocked&&activeVersion==nativeVersion){
            if(!held&&NatSplitMath.validSoc(nativeSoc)&&(explicitlyFinal&&!matchesStop||matchesFinal&&!matchesStop))
                return new Reading(nativeSoc,Source.NATIVE_MAPS,activeVersion,at);
            if(NatSplitMath.validSoc(estimate))
                return new Reading(estimate,held?Source.STALE:Source.NAT_ESTIMATED,activeVersion,at);
        }
        return new Reading(null,Source.UNAVAILABLE,activeVersion,at);
    }

    static boolean canHold(Reading reading,long version,long now,boolean blocked) {
        return !blocked&&reading!=null&&reading.percent!=null&&reading.routeVersion==version
               &&NatSplitMath.fresh(now,reading.at,12_000);
    }
}
