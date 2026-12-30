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
    private final ProviderEventTransactionService eventTransactions = Mockito.mock(ProviderEventTransactionService.class);
    private final PaymentWebhookTransactionService service =
            new PaymentWebhookTransactionService(payments, events, eventTransactions);

    private static final UUID ORDER = UUID.fromString("0192f3a1-4444-7000-8000-000000000004");

    private static PaymentProvider.Payment payment(String status, String externalReference) {
        return new PaymentProvider.Payment("pay-1", status, "CARD", "778.00", externalReference,
                Instant.parse("2026-12-30T12:00:00Z"));
    }

    private void orderExists() {
        when(payments.find(ORDER)).thenReturn(Optional.of(new OrderPaymentRepository.OrderSnapshot(
                ORDER, UUID.randomUUID(), "PENDING_PAYMENT", "MX", "MXN", new BigDecimal("778.00"), null,
                Instant.parse("2026-12-30T10:00:00Z"))));
    }

    @Test
    void completedProviderEventDoesNotRunBusinessEffectsAgain() {
        var payment = payment("approved", ORDER.toString());
        when(payments.providerEventResult(payment)).thenReturn(Optional.of("PROCESSED"));

        service.process(payment);

        verify(payments, never()).find(Mockito.any());
        verify(events, never()).handleVerified(Mockito.any(), Mockito.any());
    }

    @Test
    void unknownOrderIsRecordedAsIgnored() {
        var payment = payment("approved", "not-an-order-id");
        when(payments.providerEventResult(payment)).thenReturn(Optional.empty());

        service.process(payment);

        verify(eventTransactions).record(payment, "IGNORED_UNKNOWN_ORDER");
        verify(events, never()).handleVerified(Mockito.any(), Mockito.any());
    }

    @Test
    void verifiedKnownPaymentUsesTheSharedIdempotentHandler() {
        var payment = payment("approved", ORDER.toString());
        when(payments.providerEventResult(payment)).thenReturn(Optional.empty());
        when(payments.refundOperation(ORDER)).thenReturn(Optional.empty());
        orderExists();

        service.process(payment);

        verify(events).handleVerified(ORDER, payment);
        verify(eventTransactions).record(payment, "PROCESSED");
    }

    @Test
    void eventWithPendingRefundCanBeReplayedToRetryTheIdempotentRefund() {
        var payment = payment("approved", ORDER.toString());
        when(payments.providerEventResult(payment)).thenReturn(Optional.of("RETRYABLE_REFUND"));
        when(payments.refundOperation(ORDER))
                .thenReturn(Optional.of(new OrderPaymentRepository.RefundOperation("REQUESTED", null)));
        orderExists();

        service.process(payment);

        verify(events).handleVerified(ORDER, payment);
        verify(eventTransactions).record(payment, "RETRYABLE_REFUND");
    }
}
