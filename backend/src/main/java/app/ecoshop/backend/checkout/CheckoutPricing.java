package app.ecoshop.backend.checkout;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Reglas de importes reutilizables al cotizar y al confirmar un checkout. */
public final class CheckoutPricing {
    private CheckoutPricing() {}

    public static BigDecimal lineTotal(BigDecimal unitPrice, int quantity) {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }

    public static BigDecimal brandShipping(BigDecimal subtotal, BigDecimal rate, BigDecimal freeOver) {
        return freeOver != null && subtotal.compareTo(freeOver) >= 0 ? BigDecimal.ZERO : rate;
    }

    public static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
