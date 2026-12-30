package app.ecoshop.backend.checkout;

import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.payment.PaymentStatus;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Persiste la deduplicación y sus efectos de negocio en una sola transacción (§10.4). */
@Service
public class PaymentWebhookTransactionService {

    private final OrderPaymentRepository payments;
    private final PaymentEventHandler events;

    public PaymentWebhookTransactionService(OrderPaymentRepository payments, PaymentEventHandler events) {
        this.payments = payments;
        this.events = events;
    }

    @Transactional
    public void process(PaymentProvider.Payment payment) {
        if (!payments.insertProviderEvent(payment)) {
            return;
        }

        UUID orderId = parseOrderId(payment.externalReference());
        if (orderId == null || payments.find(orderId).isEmpty()) {
            payments.setProviderEventResult(payment, "IGNORED_UNKNOWN_ORDER");
            return;
        }

        if (PaymentStatus.fromProvider(payment.providerStatus()).isEmpty()) {
            payments.setProviderEventResult(payment, "IGNORED_UNMAPPED");
            return;
        }

        events.handleVerified(orderId, payment);
        payments.setProviderEventResult(payment, "PROCESSED");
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
