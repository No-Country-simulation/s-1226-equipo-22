package app.ecoshop.backend.checkout;

import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.payment.PaymentStatus;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Orquesta el evento sin una transacción exterior a las transiciones de pedido y pago (§10.4). */
@Service
public class PaymentWebhookTransactionService {

    private static final String RETRYABLE_REFUND = "RETRYABLE_REFUND";

    private final OrderPaymentRepository payments;
    private final PaymentEventHandler events;
    private final ProviderEventTransactionService eventTransactions;

    public PaymentWebhookTransactionService(OrderPaymentRepository payments, PaymentEventHandler events,
            ProviderEventTransactionService eventTransactions) {
        this.payments = payments;
        this.events = events;
        this.eventTransactions = eventTransactions;
    }

    public void process(PaymentProvider.Payment payment) {
        var priorResult = payments.providerEventResult(payment);
        if (priorResult.isPresent() && !RETRYABLE_REFUND.equals(priorResult.get())) {
            return;
        }

        UUID orderId = parseOrderId(payment.externalReference());
        if (orderId == null || payments.find(orderId).isEmpty()) {
            eventTransactions.record(payment, "IGNORED_UNKNOWN_ORDER");
            return;
        }

        if (PaymentStatus.fromProvider(payment.providerStatus()).isEmpty()) {
            eventTransactions.record(payment, "IGNORED_UNMAPPED");
            return;
        }

        events.handleVerified(orderId, payment);
        String result = hasPendingLateRefund(orderId, payment) ? RETRYABLE_REFUND : "PROCESSED";
        eventTransactions.record(payment, result);
    }

    private boolean hasPendingLateRefund(UUID orderId, PaymentProvider.Payment payment) {
        return "approved".equalsIgnoreCase(payment.providerStatus())
                && payments.refundOperation(orderId).map(operation -> "REQUESTED".equals(operation.status()))
                        .orElse(false);
    }

    private static UUID parseOrderId(String externalReference) {
        if (externalReference == null || externalReference.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(externalReference);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
