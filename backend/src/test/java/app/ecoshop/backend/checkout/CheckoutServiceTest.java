package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.address.Address;
import app.ecoshop.backend.address.AddressRepository;
import app.ecoshop.backend.checkout.quote.QuoteModels;
import app.ecoshop.backend.checkout.quote.QuoteService;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.payment.PaymentProperties;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.payment.PaymentProviderException;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Orquestación del checkout (ARCHITECTURE §3.5, §18.3): validación de sesión/importes, idempotencia y
 * consistencia entre el pedido y la preferencia de pago.
 */
class CheckoutServiceTest {

    private static final String REDIRECT = "https://mp.example/checkout/pref-1";

    private final QuoteService quotes = mock(QuoteService.class);
    private final CheckoutTransactionService transactions = mock(CheckoutTransactionService.class);
    private final CheckoutRepository repository = mock(CheckoutRepository.class);
    private final AddressRepository addresses = mock(AddressRepository.class);
    private final UserService users = mock(UserService.class);
    private final PaymentProvider provider = mock(PaymentProvider.class);

    private final UUID sku = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();
    private final UUID brandId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID addressId = UUID.randomUUID();
    private final CurrentUser currentUser = new CurrentUser("auth|buyer", "buyer@example.invalid", true);
    private final User user = new User(userId, "auth|buyer", "buyer@example.invalid", true, null, false,
            Instant.now(), Instant.now());
    private final CheckoutModels.Response response = new CheckoutModels.Response(orderId, "ECO-000001",
            "PENDING_PAYMENT", "MX", "MXN", List.of(),
            new CheckoutModels.Totals("698.00", "80.00", "778.00"),
            new CheckoutModels.Payment("MERCADO_PAGO", "PENDING", null, null, REDIRECT), List.of(),
            new CheckoutModels.ImpactSummary("0.58", "0.44", "nota", "2026.1"),
            new CheckoutModels.ShippingAddress("Receptor", "Calle 1", null, "Ciudad", "Estado", "00000", "5555555555"),
            Instant.now(), Instant.now(), Instant.now());

    private CheckoutService service(boolean configured) {
        var properties = new PaymentProperties(configured ? "TEST-TOKEN" : null, null, null, null, null, 10);
        return new CheckoutService(quotes, transactions, repository, addresses, users, provider, properties);
    }

    private static PaymentProviderException definitive(String message) {
        return new PaymentProviderException(message, null, PaymentProviderException.Failure.DEFINITIVE);
    }

    private CheckoutModels.Request request(String unitPrice, String lineTotal, String shipping, String total) {
        return new CheckoutModels.Request("MX", List.of(new CheckoutModels.Line(sku, 2)), addressId,
                "MERCADO_PAGO", List.of(new CheckoutModels.ExpectedLine(sku, 2, unitPrice, lineTotal)),
                shipping, new CheckoutModels.ExpectedTotal(total, "MXN"));
    }

    private CheckoutModels.Request validRequest() {
        return request("349.00", "698.00", "80.00", "778.00");
    }

    private void stubSuccess() {
        when(users.ensureProfile(currentUser)).thenReturn(user);
        when(quotes.quote(any(), any())).thenReturn(new QuoteModels.Response("MX", "MXN",
                List.of(new QuoteModels.Item(sku, 2, "349.00", "698.00", 10)),
                new QuoteModels.Totals("698.00", "80.00", "778.00"),
                new QuoteModels.ImpactSummary("0.58", "0.44", "nota", "2026.1"), false));
        when(addresses.findById(addressId)).thenReturn(Optional.of(new Address(addressId, userId, "MX",
                "Receptor", "Calle 1", null, "Ciudad", "Estado", "00000", "5555555555",
                Instant.now(), Instant.now())));
        when(repository.sku(sku, "MX")).thenReturn(Optional.of(new CheckoutRepository.SkuSnapshot(
                productId, brandId, "Producto", "{\"t\":\"M\"}", new BigDecimal("0.291"),
                new BigDecimal("0.513"), "LOW_IMPACT")));
        when(repository.findIdempotency(userId, "key")).thenReturn(Optional.empty());
        when(transactions.start(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new CheckoutTransactionService.Started(orderId, Instant.now()));
        when(repository.preferenceSource(orderId)).thenReturn(Optional.of(new CheckoutRepository.PreferenceSource(
                "MX", "MXN", new BigDecimal("778.00"), Instant.now(),
                List.of(new PaymentProvider.CheckoutItem("Producto", 2, "349.00")))));
        when(provider.createCheckout(any())).thenReturn(new PaymentProvider.CheckoutResult("pref-1", REDIRECT));
        when(transactions.complete(any(), any(), any(), any(), any(), any())).thenReturn(response);
    }

    @Test
    void rejectsCheckoutWhenPaymentIsNotConfigured() {
        assertThatThrownBy(() -> service(false).confirm("key", validRequest(), currentUser))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        verifyNoInteractions(quotes, transactions, provider, users, addresses);
    }

    @Test
    void rejectsBlankKeyAndUnsupportedProvider() {
        assertThatThrownBy(() -> service(true).confirm("", validRequest(), currentUser))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INVALID_REQUEST));

        var wrongProvider = new CheckoutModels.Request("MX", List.of(new CheckoutModels.Line(sku, 2)), addressId,
                "STRIPE", List.of(new CheckoutModels.ExpectedLine(sku, 2, "349.00", "698.00")), "80.00",
                new CheckoutModels.ExpectedTotal("778.00", "MXN"));
        assertThatThrownBy(() -> service(true).confirm("key", wrongProvider, currentUser))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INVALID_REQUEST));
        verifyNoInteractions(transactions, provider);
    }

    @Test
    void priceChangeIsRejectedWithoutAnyEffect() {
        stubSuccess();
        assertThatThrownBy(() -> service(true).confirm("key", request("350.00", "700.00", "78.00", "778.00"), currentUser))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.code()).isEqualTo(ErrorCode.PRICE_CHANGED);
                    assertThat(ex.details()).isNotEmpty();
                });
        verifyNoInteractions(transactions, provider);
    }

    @Test
    void createsThePreferenceAndCompletesTheOrder() {
        stubSuccess();
        var result = service(true).confirm("key", validRequest(), currentUser);
        assertThat(result).isSameAs(response);
        verify(provider).createCheckout(any());
        verify(transactions).complete(userId, "key", orderId, new BigDecimal("778.00"), "pref-1", REDIRECT);
    }

    @Test
    void compensatesAndReportsProviderFailure() {
        stubSuccess();
        when(provider.createCheckout(any())).thenThrow(definitive("boom"));
        assertThatThrownBy(() -> service(true).confirm("key", validRequest(), currentUser))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.PAYMENT_PROVIDER_ERROR));
        verify(transactions).compensate(orderId);
        verify(transactions, never()).complete(any(), any(), any(), any(), any(), any());
    }

    @Test
    void keepsTheOrderForRetryWhenTheProviderFailureIsAmbiguous() {
        stubSuccess();
        when(provider.createCheckout(any())).thenThrow(new PaymentProviderException("boom"));
        assertThatThrownBy(() -> service(true).confirm("key", validRequest(), currentUser))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.PAYMENT_PROVIDER_ERROR));
        verify(transactions, never()).compensate(any());
        verify(transactions, never()).complete(any(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectsAKeyReusedWithADifferentBody() {
        stubSuccess();
        when(repository.findIdempotency(userId, "key")).thenReturn(Optional.of(
                new CheckoutRepository.Idempotency("a-different-hash", "{\"order_id\":\"" + orderId + "\"}")));
        assertThatThrownBy(() -> service(true).confirm("key", validRequest(), currentUser))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED));
        verifyNoInteractions(provider);
    }

    @Test
    void replayingTheSameKeyReturnsTheStoredResponse() {
        stubSuccess();
        var service = service(true);
        assertThat(service.confirm("key", validRequest(), currentUser)).isSameAs(response);

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(transactions).start(any(), anyString(), hash.capture(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any());

        when(repository.findIdempotency(userId, "key")).thenReturn(Optional.of(
                new CheckoutRepository.Idempotency(hash.getValue(), "final")));
        when(repository.snapshotResponse("final")).thenReturn(Optional.of(response));

        assertThat(service.confirm("key", validRequest(), currentUser)).isSameAs(response);
        verify(transactions, times(1)).start(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any());
        verify(provider, times(1)).createCheckout(any());
    }
}
