package app.ecoshop.backend.checkout.quote;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuoteServiceTest {
    private final QuoteRepository repository = mock(QuoteRepository.class);
    private final QuoteService service = new QuoteService(repository, new DemoProperties("MX", "MXN"));
    private final UUID skuId = UUID.randomUUID();
    private final UUID brandId = UUID.randomUUID();
    private final UUID addressId = UUID.randomUUID();
    private final CurrentUser user = new CurrentUser("auth|owner", null, false);

    private QuoteModels.Sku sku(int available, BigDecimal baseline) {
        return new QuoteModels.Sku(skuId, UUID.randomUUID(), brandId, true, "ACTIVE",
                new BigDecimal("349.00"), "MXN", available, new BigDecimal("80.00"),
                null, new BigDecimal("0.291"), baseline, "2026.1");
    }

    private QuoteModels.Sku impactSku(UUID id, UUID brand, BigDecimal footprint, BigDecimal baseline, String version) {
        return new QuoteModels.Sku(id, UUID.randomUUID(), brand, true, "ACTIVE",
                new BigDecimal("349.00"), "MXN", 99, new BigDecimal("80.00"),
                null, footprint, baseline, version);
    }

    private QuoteModels.Sku shippingSku(UUID id, UUID brand, BigDecimal price, BigDecimal shipping, BigDecimal freeOver) {
        return new QuoteModels.Sku(id, UUID.randomUUID(), brand, true, "ACTIVE",
                price, "MXN", 99, shipping, freeOver, null, null, null);
    }

    private QuoteModels.Request request(Integer quantity, UUID address) {
        return new QuoteModels.Request("MX", List.of(new QuoteModels.Line(skuId, quantity)), address);
    }

    @Test
    void anonymousQuoteHasPendingShippingAndNoTotal() {
        when(repository.sku(skuId, "MX")).thenReturn(Optional.of(sku(12, new BigDecimal("0.513"))));
        var result = service.quote(request(2, null), null);
        assertThat(result.shippingPending()).isTrue();
        assertThat(result.totals()).isEqualTo(new QuoteModels.Totals("698.00", null, null));
        assertThat(result.impactSummary().footprintKgCo2e()).isEqualTo("0.58");
        assertThat(result.impactSummary().avoidedVsBaselineKgCo2e()).isEqualTo("0.44");
    }

    @Test
    void ownedAddressIncludesShipping() {
        when(repository.address(addressId)).thenReturn(Optional.of(new QuoteModels.Address(addressId, user.subject(), "MX")));
        when(repository.sku(skuId, "MX")).thenReturn(Optional.of(sku(12, null)));
        var result = service.quote(request(2, addressId), user);
        assertThat(result.shippingPending()).isFalse();
        assertThat(result.totals()).isEqualTo(new QuoteModels.Totals("698.00", "80.00", "778.00"));
        assertThat(result.impactSummary().avoidedVsBaselineKgCo2e()).isNull();
    }

    @Test
    void addressRequiresAuthentication() {
        assertThatThrownBy(() -> service.quote(request(1, addressId), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("UNAUTHENTICATED"));
    }

    @Test
    void foreignAndMissingAddressesAreRejected() {
        when(repository.address(addressId)).thenReturn(Optional.of(new QuoteModels.Address(addressId, "auth|other", "MX")));
        assertThatThrownBy(() -> service.quote(request(1, addressId), user))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("FORBIDDEN"));
        when(repository.address(addressId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.quote(request(1, addressId), user))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("ADDRESS_NOT_FOUND"));
    }

    @Test
    void wrongAddressCountryIsRejected() {
        when(repository.address(addressId)).thenReturn(Optional.of(new QuoteModels.Address(addressId, user.subject(), "AR")));
        assertThatThrownBy(() -> service.quote(request(1, addressId), user))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("ADDRESS_COUNTRY_MISMATCH"));
    }

    @Test
    void invalidQuantityCountryAndStockAreRejected() {
        assertThatThrownBy(() -> service.quote(request(0, null), null)).isInstanceOf(QuoteFailure.class);
        assertThatThrownBy(() -> service.quote(request(21, null), null)).isInstanceOf(QuoteFailure.class);
        assertThatThrownBy(() -> service.quote(new QuoteModels.Request("AR", request(1, null).lines(), null), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("COUNTRY_NOT_ENABLED"));
        when(repository.sku(skuId, "MX")).thenReturn(Optional.of(sku(1, null)));
        assertThatThrownBy(() -> service.quote(request(2, null), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("INSUFFICIENT_STOCK"));
    }

    @Test
    void duplicateSkuCannotBypassStockValidation() {
        var line = new QuoteModels.Line(skuId, 1);
        when(repository.sku(skuId, "MX")).thenReturn(Optional.of(sku(1, null)));
        assertThatThrownBy(() -> service.quote(new QuoteModels.Request("MX", List.of(line, line), null), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("INVALID_REQUEST"));
    }

    @Test
    void limiterRejectsExcessRequests() {
        var limiter = new QuoteRateLimiter(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        for (int n = 0; n < 120; n++) limiter.check("test");
        assertThatThrownBy(() -> limiter.check("test"))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("RATE_LIMITED"));
    }

    @Test
    void mixedBaselineReturnsNullAvoided() {
        var withBaseline = UUID.randomUUID();
        var withoutBaseline = UUID.randomUUID();
        when(repository.sku(withBaseline, "MX")).thenReturn(Optional.of(
                impactSku(withBaseline, brandId, new BigDecimal("0.291"), new BigDecimal("0.513"), "2026.1")));
        when(repository.sku(withoutBaseline, "MX")).thenReturn(Optional.of(
                impactSku(withoutBaseline, brandId, new BigDecimal("0.400"), null, "2026.1")));
        var result = service.quote(new QuoteModels.Request("MX",
                List.of(new QuoteModels.Line(withBaseline, 1), new QuoteModels.Line(withoutBaseline, 1)), null), null);
        assertThat(result.impactSummary().footprintKgCo2e()).isEqualTo("0.69");
        assertThat(result.impactSummary().avoidedVsBaselineKgCo2e()).isNull();
    }

    @Test
    void missingFootprintOrFactorVersionReturnsNullImpact() {
        var id = UUID.randomUUID();
        when(repository.sku(id, "MX")).thenReturn(Optional.of(
                impactSku(id, brandId, null, new BigDecimal("0.5"), "2026.1")));
        var result = service.quote(new QuoteModels.Request("MX", List.of(new QuoteModels.Line(id, 1)), null), null);
        assertThat(result.impactSummary().footprintKgCo2e()).isNull();
        assertThat(result.impactSummary().avoidedVsBaselineKgCo2e()).isNull();
        assertThat(result.impactSummary().factorSetVersion()).isNull();
    }

    @Test
    void mixedFactorVersionsReturnNullVersionButKeepFootprint() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        when(repository.sku(first, "MX")).thenReturn(Optional.of(
                impactSku(first, brandId, new BigDecimal("0.291"), new BigDecimal("0.513"), "2026.1")));
        when(repository.sku(second, "MX")).thenReturn(Optional.of(
                impactSku(second, brandId, new BigDecimal("0.400"), new BigDecimal("0.600"), "2026.2")));
        var result = service.quote(new QuoteModels.Request("MX",
                List.of(new QuoteModels.Line(first, 1), new QuoteModels.Line(second, 1)), null), null);
        assertThat(result.impactSummary().factorSetVersion()).isNull();
        assertThat(result.impactSummary().footprintKgCo2e()).isEqualTo("0.69");
        assertThat(result.impactSummary().avoidedVsBaselineKgCo2e()).isEqualTo("0.42");
    }

    @Test
    void multiBrandShippingAppliesFreeThresholdPerBrand() {
        var brandA = UUID.randomUUID();
        var brandB = UUID.randomUUID();
        var idA = UUID.randomUUID();
        var idB = UUID.randomUUID();
        when(repository.sku(idA, "MX")).thenReturn(Optional.of(
                shippingSku(idA, brandA, new BigDecimal("600.00"), new BigDecimal("50.00"), new BigDecimal("500.00"))));
        when(repository.sku(idB, "MX")).thenReturn(Optional.of(
                shippingSku(idB, brandB, new BigDecimal("100.00"), new BigDecimal("30.00"), new BigDecimal("500.00"))));
        when(repository.address(addressId)).thenReturn(Optional.of(new QuoteModels.Address(addressId, user.subject(), "MX")));
        var result = service.quote(new QuoteModels.Request("MX",
                List.of(new QuoteModels.Line(idA, 1), new QuoteModels.Line(idB, 1)), addressId), user);
        assertThat(result.totals()).isEqualTo(new QuoteModels.Totals("700.00", "30.00", "730.00"));
    }

    @Test
    void skuWithoutPriceOrShippingRateIsNotQuotable() {
        var withoutPrice = UUID.randomUUID();
        var withoutShipping = UUID.randomUUID();
        when(repository.sku(withoutPrice, "MX")).thenReturn(Optional.of(
                new QuoteModels.Sku(withoutPrice, UUID.randomUUID(), brandId, true, "ACTIVE",
                        null, "MXN", 5, new BigDecimal("80.00"), null, null, null, null)));
        when(repository.sku(withoutShipping, "MX")).thenReturn(Optional.of(
                new QuoteModels.Sku(withoutShipping, UUID.randomUUID(), brandId, true, "ACTIVE",
                        new BigDecimal("349.00"), "MXN", 5, null, null, null, null, null)));
        assertThatThrownBy(() -> service.quote(
                new QuoteModels.Request("MX", List.of(new QuoteModels.Line(withoutPrice, 1)), null), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("INVALID_REQUEST"));
        assertThatThrownBy(() -> service.quote(
                new QuoteModels.Request("MX", List.of(new QuoteModels.Line(withoutShipping, 1)), null), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("INVALID_REQUEST"));
    }

    @Test
    void inactiveSkuOrProductIsRejected() {
        var id = UUID.randomUUID();
        when(repository.sku(id, "MX")).thenReturn(Optional.of(
                new QuoteModels.Sku(id, UUID.randomUUID(), brandId, false, "ACTIVE",
                        new BigDecimal("349.00"), "MXN", 5, new BigDecimal("80.00"), null,
                        new BigDecimal("0.3"), null, "2026.1")));
        assertThatThrownBy(() -> service.quote(
                new QuoteModels.Request("MX", List.of(new QuoteModels.Line(id, 1)), null), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("INVALID_REQUEST"));
        when(repository.sku(id, "MX")).thenReturn(Optional.of(
                new QuoteModels.Sku(id, UUID.randomUUID(), brandId, true, "ARCHIVED",
                        new BigDecimal("349.00"), "MXN", 5, new BigDecimal("80.00"), null,
                        new BigDecimal("0.3"), null, "2026.1")));
        assertThatThrownBy(() -> service.quote(
                new QuoteModels.Request("MX", List.of(new QuoteModels.Line(id, 1)), null), null))
                .isInstanceOfSatisfying(QuoteFailure.class, e -> assertThat(e.code()).isEqualTo("INVALID_REQUEST"));
    }
}
