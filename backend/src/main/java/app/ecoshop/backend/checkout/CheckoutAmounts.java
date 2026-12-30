package app.ecoshop.backend.checkout;

import app.ecoshop.backend.checkout.quote.QuoteModels;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/** Compara los importes confirmados con una cotización completa del servidor. */
public final class CheckoutAmounts {
    private CheckoutAmounts() {}

    public record Item(UUID skuId, Integer quantity, String unitPrice, String lineTotal) {}
    public record Total(String amount, String currency) {}
    public record Confirmation(List<Item> items, String shipping, Total total) {}

    public static boolean matches(Confirmation confirmed, QuoteModels.Response current) {
        if (confirmed == null || confirmed.items() == null || confirmed.total() == null
                || current == null || current.shippingPending() || current.totals() == null
                || current.items() == null || confirmed.items().size() != current.items().size()
                || !current.currency().equals(confirmed.total().currency())
                || !sameAmount(confirmed.shipping(), current.totals().shipping())
                || !sameAmount(confirmed.total().amount(), current.totals().total())) {
            return false;
        }
        var items = new HashMap<UUID, Item>();
        for (var item : confirmed.items()) {
            if (item == null || item.skuId() == null || items.putIfAbsent(item.skuId(), item) != null) {
                return false;
            }
        }
        for (var item : current.items()) {
            var expected = items.remove(item.skuId());
            if (expected == null || expected.quantity() == null || expected.quantity() != item.quantity()
                    || !sameAmount(expected.unitPrice(), item.unitPrice())
                    || !sameAmount(expected.lineTotal(), item.lineTotal())) {
                return false;
            }
        }
        return items.isEmpty();
    }

    private static boolean sameAmount(String expected, String actual) {
        if (expected == null || actual == null || !expected.matches("[0-9]+\\.[0-9]{2}")
                || !actual.matches("[0-9]+\\.[0-9]{2}")) {
            return false;
        }
        return new BigDecimal(expected).compareTo(new BigDecimal(actual)) == 0;
    }
}
