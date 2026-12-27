package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CheckoutPricingTest {
    @Test
    void appliesFreeShippingAtThreshold() {
        var rate = new BigDecimal("80.00");
        var threshold = new BigDecimal("500.00");
        assertThat(CheckoutPricing.brandShipping(new BigDecimal("499.99"), rate, threshold)).isEqualByComparingTo(rate);
        assertThat(CheckoutPricing.brandShipping(threshold, rate, threshold)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(CheckoutPricing.brandShipping(threshold, rate, null)).isEqualByComparingTo(rate);
    }

    @Test
    void calculatesAndFormatsLineAmounts() {
        var total = CheckoutPricing.lineTotal(new BigDecimal("349.00"), 2);
        assertThat(CheckoutPricing.money(total)).isEqualTo("698.00");
    }
}
