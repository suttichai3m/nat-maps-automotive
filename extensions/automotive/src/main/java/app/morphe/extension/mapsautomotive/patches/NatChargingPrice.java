package app.morphe.extension.mapsautomotive.patches;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class NatChargingPrice {
    static long cents(String mode, String billed, String rate, String fees, String discount, String total) {
        BigDecimal amount;
        switch (mode) {
            case "free": return 0;
            case "paid": amount = decimal(total); break;
            case "per_kwh":
                BigDecimal energy = decimal(billed), price = decimal(rate);
                if (energy.signum() <= 0 || price.signum() <= 0) throw new IllegalArgumentException();
                amount = energy.multiply(price).add(optional(fees)).subtract(optional(discount));
                break;
            default: throw new IllegalArgumentException();
        }
        if (amount.signum() < 0 || amount.compareTo(new BigDecimal("1000000")) > 0)
            throw new IllegalArgumentException();
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    static BigDecimal decimal(String raw) {
        if (raw == null || !raw.matches("[0-9]{1,7}(\\.[0-9]{1,3})?")) throw new IllegalArgumentException();
        return new BigDecimal(raw);
    }

    static BigDecimal optional(String raw) {
        return raw == null || raw.isEmpty() ? BigDecimal.ZERO : decimal(raw);
    }
}
