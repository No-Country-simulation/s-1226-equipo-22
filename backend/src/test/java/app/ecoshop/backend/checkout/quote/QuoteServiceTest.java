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
}
