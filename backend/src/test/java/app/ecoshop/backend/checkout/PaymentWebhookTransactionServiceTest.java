package app.ecoshop.backend.checkout;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.payment.PaymentProvider;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class PaymentWebhookTransactionServiceTest {

    private final OrderPaymentRepository payments = Mockito.mock(OrderPaymentRepository.class);
    private final PaymentEventHandler events = Mockito.mock(PaymentEventHandler.class);
    private final PaymentWebhookTransactionService service = new PaymentWebhookTransactionService(payments, events);

    private static final UUID ORDER = UUID.fromString("0192f3a1-4444-7000-8000-000000000004");

    private static PaymentProvider.Payment payment(String externalReference) {
        return new PaymentProvider.Payment("pay-1", "approved", "CARD", "778.00", externalReference,
                Instant.parse("2026-12-30T12:00:00Z"));
    }

    @Test
    void repeatedProviderEventDoesNotRunBusinessEffectsAgain() {
        when(payments.insertProviderEvent(Mockito.any())).thenReturn(false);

        service.process(payment(ORDER.toString()));

        verify(payments, never()).find(Mockito.any());
        verify(events, never()).handleVerified(Mockito.any(), Mockito.any());
    }

    @Test
    void unknownOrderIsRecordedAndIgnored() {
        var payment = payment("not-an-order-id");
        when(payments.insertProviderEvent(payment)).thenReturn(true);

        service.process(payment);

        verify(payments).setProviderEventResult(payment, "IGNORED_UNKNOWN_ORDER");
        verify(events, never()).handleVerified(Mockito.any(), Mockito.any());
    }

    @Test
    void verifiedKnownPaymentUsesTheSharedIdempotentHandler() {
        var payment = payment(ORDER.toString());
        when(payments.insertProviderEvent(payment)).thenReturn(true);
        when(payments.find(ORDER)).thenReturn(Optional.of(new OrderPaymentRepository.OrderSnapshot(
                ORDER, UUID.randomUUID(), "PENDING_PAYMENT", "MX", "MXN", new BigDecimal("778.00"), null,
                Instant.parse("2026-12-30T10:00:00Z"))));

        service.process(payment);

        verify(events).handleVerified(ORDER, payment);
        verify(payments).setProviderEventResult(payment, "PROCESSED");
    }
}
