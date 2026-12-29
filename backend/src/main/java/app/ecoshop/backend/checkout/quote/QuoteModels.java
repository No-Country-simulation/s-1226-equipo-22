package app.ecoshop.backend.checkout.quote;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class QuoteModels {
    private QuoteModels() {}

    public record Request(String country, List<Line> lines, UUID shippingAddressId) {}
    public record Line(UUID skuId, Integer quantity) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Response(String country, String currency, List<Item> items, Totals totals,
                           ImpactSummary impactSummary, boolean shippingPending) {}
    public record Item(UUID skuId, int quantity, String unitPrice, String lineTotal, int availableQuantity) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Totals(String items, String shipping, String total) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ImpactSummary(String footprintKgCo2e, String avoidedVsBaselineKgCo2e,
                                String methodNote, String factorSetVersion) {}

    public record Sku(UUID id, UUID productId, UUID brandId, boolean active, String productStatus,
                      BigDecimal price, String currency, int available, BigDecimal shipping,
                      BigDecimal freeOver, BigDecimal footprint, BigDecimal baseline, String factorSetVersion) {}
    public record Address(UUID id, String subject, String country) {}
}
