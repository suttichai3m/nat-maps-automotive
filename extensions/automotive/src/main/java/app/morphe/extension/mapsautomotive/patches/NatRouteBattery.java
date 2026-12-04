package app.morphe.extension.mapsautomotive.patches;

/** Verifies a final forecast independently of the intermediate SOC shown by Maps. */
final class NatRouteBattery {
    private NatRouteBattery(){}

    static Integer finalSoc(long uiSession,long forecastSession,long uiVersion,long forecastVersion,
                            long activeVersion,boolean pending,int finalSoc){
        return !pending&&uiSession>=0&&uiSession==forecastSession&&uiVersion==forecastVersion
                &&uiVersion==activeVersion&&NatSplitMath.validSoc(finalSoc)?finalSoc:null;
    }
}
