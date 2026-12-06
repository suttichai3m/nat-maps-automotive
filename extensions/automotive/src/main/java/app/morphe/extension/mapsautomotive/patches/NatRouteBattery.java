package app.morphe.extension.mapsautomotive.patches;

/** Verifies a final forecast independently of the intermediate SOC shown by Maps. */
final class NatRouteBattery {
    private NatRouteBattery(){}

    static Integer finalSoc(long uiSession,long forecastSession,long uiVersion,long forecastVersion,
                            long activeVersion,boolean pending,int finalSoc){
        return !pending&&uiSession>=0&&uiSession==forecastSession&&uiVersion==forecastVersion
                &&uiVersion==activeVersion&&NatSplitMath.validSoc(finalSoc)?finalSoc:null;
    }
    private static final long HOLD_MS = 125_000;
    enum Source { NATIVE_MAPS, NAT_ESTIMATED, UNAVAILABLE }

    static final class Reading {
        final Integer percent;
        final Source source;
        final long routeVersion, at;
        final boolean stale;
        Reading(Integer percent,Source source,long routeVersion,long at,boolean stale){
            this.percent=percent;this.source=source;this.routeVersion=routeVersion;this.at=at;this.stale=stale;
        }
        Reading held(){return new Reading(percent,source,routeVersion,at,true);}
        Integer freshPercent(){return stale?null:percent;}
    }

    static Reading resolve(long activeVersion, boolean blocked, boolean held, long nativeVersion, long at,
                           Integer nativeSoc, boolean explicitlyFinal, boolean matchesFinal, boolean matchesStop,
                           Integer estimate) {
        if(!blocked&&activeVersion==nativeVersion){
            if(!held&&NatSplitMath.validSoc(nativeSoc)&&(explicitlyFinal&&!matchesStop||matchesFinal&&!matchesStop))
                return new Reading(nativeSoc,Source.NATIVE_MAPS,activeVersion,at,false);
            if(NatSplitMath.validSoc(estimate))
                return new Reading(estimate,Source.NAT_ESTIMATED,activeVersion,at,held);
        }
        return new Reading(null,Source.UNAVAILABLE,activeVersion,at,false);
    }

    static boolean canHold(Reading reading,long version,long now,boolean blocked) {
        return !blocked&&reading!=null&&reading.percent!=null&&reading.routeVersion==version
               &&NatSplitMath.fresh(now,reading.at,HOLD_MS);
    }
    /** Owned by the Maps view. Unknown data may age, but unverified identity cannot extend it. */
    static final class Hold {
        private Reading last;
        private long session=-1;
        long session(){return last==null?-1:session;}
        long lastAccepted(){return last==null?-1:last.at;}

        Reading update(Reading candidate,long version,long activeSession,long now,
                       boolean identityVerified,boolean invalidated) {
            if(invalidated||last!=null&&(last.routeVersion!=version||session!=activeSession))last=null;
            if(!invalidated&&candidate.freshPercent()!=null&&candidate.routeVersion==version&&(last==null||candidate.at>=last.at)){
                last=candidate;
                session=activeSession;
                return candidate;
            }
            if(canHold(last,version,now,invalidated||!identityVerified))return last.held();
            last=null;
            return new Reading(null,Source.UNAVAILABLE,version,now,false);
        }
    }
}
