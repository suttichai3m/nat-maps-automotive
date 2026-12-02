package app.morphe.extension.mapsautomotive.patches;

final class NatVehicleSignalRules {
    private NatVehicleSignalRules() {}

    static String battery12v(Object raw,int normalCode,int lowCode) {
        if(raw instanceof Enum<?>){
            String label=((Enum<?>)raw).name();
            if("NORMAL".equals(label)||"BODYWORK_BATTERY_VOLTAGE_LEVEL_NORMAL".equals(label))return "Normal";
            if("LOW".equals(label)||"BODYWORK_BATTERY_VOLTAGE_LEVEL_LOW".equals(label))return "Low";
            return "—";
        }
        if(!(raw instanceof Byte||raw instanceof Short||raw instanceof Integer||raw instanceof Long))return "—";
        long code=((Number)raw).longValue();
        boolean normal=normalCode!=Integer.MIN_VALUE&&code==normalCode;
        boolean low=lowCode!=Integer.MIN_VALUE&&code==lowCode;
        return normal==low?"—":normal?"Normal":"Low";
    }
}
