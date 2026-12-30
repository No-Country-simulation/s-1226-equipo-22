package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import app.ecoshop.backend.checkout.quote.QuoteModels;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CheckoutAmountsTest {
    private static final UUID SKU = UUID.fromString("0192f3a1-1111-7000-8000-000000000001");

    private QuoteModels.Response quote() {
        return new QuoteModels.Response("MX", "MXN",
                List.of(new QuoteModels.Item(SKU, 2, "349.00", "698.00", 10)),
                new QuoteModels.Totals("698.00", "80.00", "778.00"), null, false);
    }

    private CheckoutAmounts.Confirmation confirmation(String unit, String line, String shipping, String total,
                                                       String currency) {
        return new CheckoutAmounts.Confirmation(
                List.of(new CheckoutAmounts.Item(SKU, 2, unit, line)), shipping,
                new CheckoutAmounts.Total(total, currency));
    }

    @Test
    void acceptsMatchingAmounts() {
        assertThat(CheckoutAmounts.matches(confirmation("349.00", "698.00", "80.00", "778.00", "MXN"), quote())).isTrue();
    }

    @Test
    void detectsChangesEvenWhenTotalIsUnchanged() {
        assertThat(CheckoutAmounts.matches(confirmation("350.00", "700.00", "78.00", "778.00", "MXN"), quote())).isFalse();
        assertThat(CheckoutAmounts.matches(confirmation("349.00", "697.00", "80.00", "778.00", "MXN"), quote())).isFalse();
        assertThat(CheckoutAmounts.matches(confirmation("349.00", "698.00", "81.00", "778.00", "MXN"), quote())).isFalse();
        assertThat(CheckoutAmounts.matches(confirmation("349.00", "698.00", "80.00", "779.00", "MXN"), quote())).isFalse();
        assertThat(CheckoutAmounts.matches(confirmation("349.00", "698.00", "80.00", "778.00", "USD"), quote())).isFalse();
    }

    @Test
    void rejectsIncompleteOrMalformedConfirmations() {
        assertThat(CheckoutAmounts.matches(null, quote())).isFalse();
        assertThat(CheckoutAmounts.matches(confirmation("349", "698.00", "80.00", "778.00", "MXN"), quote())).isFalse();
        var item = new CheckoutAmounts.Item(SKU, 2, "349.00", "698.00");
        var duplicate = new CheckoutAmounts.Confirmation(List.of(item, item), "80.00",
                new CheckoutAmounts.Total("778.00", "MXN"));
        assertThat(CheckoutAmounts.matches(duplicate, quote())).isFalse();
    }
}
