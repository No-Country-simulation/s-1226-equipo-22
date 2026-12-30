package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.payment.PaymentProviderException;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class PaymentWebhookServiceTest {

    private final PaymentProvider provider = Mockito.mock(PaymentProvider.class);
    private final PaymentWebhookTransactionService transactions = Mockito.mock(PaymentWebhookTransactionService.class);
    private PaymentWebhookService service;

    @BeforeEach
    void setUp() {
        service = new PaymentWebhookService(new DemoProperties("MX", "MXN"), provider, transactions);
    }

    @Test
    void rejectsAnInvalidSignatureWithoutLookingUpOrChangingThePayment() {
        when(provider.verifyWebhook(Mockito.any())).thenReturn(false);

        assertThatThrownBy(() -> service.receive("MX", "pay-1", "req-1", "bad", "payment"))
                .isInstanceOf(ApiException.class)
                .hasMessage("La firma de la notificación no es válida.");

        verify(provider, never()).getPayment(Mockito.any());
        verify(transactions, never()).process(Mockito.any());
    }

    @Test
    void queriesMercadoPagoAndSendsOnlyTheVerifiedPaymentToTheSharedHandler() {
        when(provider.verifyWebhook(Mockito.any())).thenReturn(true);
        var payment = new PaymentProvider.Payment("pay-1", "approved", "CREDIT_CARD", "778.00",
                "0192f3a1-4444-7000-8000-000000000004", Instant.parse("2026-12-30T12:00:00Z"));
        when(provider.getPayment("pay-1")).thenReturn(payment);

        service.receive("MX", "pay-1", "req-1", "ts=1,v1=signed", "payment");

        verify(provider).getPayment("pay-1");
        verify(transactions).process(payment);
    }

    @Test
    void rejectsANotificationForAnotherCountryBeforeCheckingItsSignature() {
        assertThatThrownBy(() -> service.receive("US", "pay-1", "req-1", "signed", "payment"))
                .isInstanceOf(ApiException.class);

        verify(provider, never()).verifyWebhook(Mockito.any());
        verify(provider, never()).getPayment(Mockito.any());
    }

    @Test
    void rejectsProviderResponsesWithoutAnUpdateTimestamp() {
        when(provider.verifyWebhook(Mockito.any())).thenReturn(true);
        when(provider.getPayment("pay-1"))
                .thenReturn(new PaymentProvider.Payment("pay-1", "approved", "CARD", "778.00"));

        assertThatThrownBy(() -> service.receive("MX", "pay-1", "req-1", "signed", "payment"))
                .isInstanceOf(PaymentProviderException.class);

        verify(transactions, never()).process(Mockito.any());
    }
}
