package app.morphe.extension.mapsautomotive.patches;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Converts typed or pasted amounts to the charging receipt wire format. */
final class NatChargingAmount {
    private NatChargingAmount() {}

    static String normalize(String input, int places) {
        String value = input.trim();
        if (value.isEmpty()) return "";
        boolean englishGrouped = value.matches("[0-9]{1,3}(,[0-9]{3})+(\\.[0-9]{1,"+places+"})?");
        if (englishGrouped && (places<3 || value.indexOf(',')!=value.lastIndexOf(',') || value.contains(".")))
            value = value.replace(",", "");
        else if (value.matches("[0-9]{1,3}(\\.[0-9]{3})+,[0-9]{1,"+places+"}"))
            value = value.replace(".", "").replace(',', '.');
        else value = value.replace(',', '.');
        if (!value.matches("[0-9]{1,7}(\\.[0-9]{1,"+places+"})?"))
            throw new IllegalArgumentException("Invalid decimal");
        return value;
    }

    static String rate(long cents, String energy) {
        if (energy.isEmpty()) return null;
        BigDecimal kwh = NatChargingPrice.decimal(energy);
        if (cents < 0 || kwh.signum() <= 0) return null;
        return BigDecimal.valueOf(cents, 2).divide(kwh, 2, RoundingMode.HALF_UP).toPlainString();
    }
}
