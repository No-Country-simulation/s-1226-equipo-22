package app.ecoshop.backend.checkout;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Contratos públicos del checkout (ARCHITECTURE §3.5, §4.1, §6.2).
 *
 * <p>La solicitud reproduce el cuerpo confirmado por el cliente; la respuesta es el pedido canónico que
 * el Frontend usa también en {@code GET /api/v1/orders/{id}}.
 */
public final class CheckoutModels {
    private CheckoutModels() {}

    public record Request(
            String country,
            List<Line> items,
            UUID shippingAddressId,
            String paymentProvider,
            List<ExpectedLine> expectedItems,
            String expectedShipping,
            ExpectedTotal expectedTotal) {}

    public record Line(UUID skuId, Integer quantity) {}

    public record ExpectedLine(UUID skuId, Integer quantity, String unitPrice, String lineTotal) {}

    public record ExpectedTotal(String amount, String currency) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Response(
            UUID id,
            String orderNumber,
            String status,
            String country,
            String currency,
            List<Item> items,
            Totals totals,
            Payment payment,
            List<Fulfillment> fulfillments,
            ImpactSummary impactSummary,
            ShippingAddress shippingAddress,
            Instant reservationExpiresAt,
            Instant createdAt,
            Instant updatedAt) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Item(
            UUID skuId,
            UUID productId,
            UUID brandId,
            String name,
            Object skuAttributes,
            int quantity,
            String unitPrice,
            String lineTotal,
            String footprintKgCo2eUnit,
            String impactLevel) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Totals(String items, String shipping, String total) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Payment(
            String provider, String status, String method, Instant approvedAt, String redirectUrl) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Fulfillment(
            UUID id, UUID brandId, String brandName, String status, String trackingCode,
            String shippingCost) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ImpactSummary(
            String footprintKgCo2e,
            String avoidedVsBaselineKgCo2e,
            String methodNote,
            String factorSetVersion) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ShippingAddress(
            String recipientName, String line1, String line2, String city, String stateRegion,
            String postalCode, String phone) {}
}
