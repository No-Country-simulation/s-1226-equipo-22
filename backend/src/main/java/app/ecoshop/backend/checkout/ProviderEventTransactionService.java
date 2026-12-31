package app.ecoshop.backend.checkout;

import app.ecoshop.backend.payment.PaymentProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Persiste el resultado idempotente del webhook en una transacción corta e independiente. */
@Service
public class ProviderEventTransactionService {

    private final OrderPaymentRepository payments;

    public ProviderEventTransactionService(OrderPaymentRepository payments) {
        this.payments = payments;
    }

    @Transactional
    public void record(PaymentProvider.Payment payment, String result) {
        payments.recordProviderEvent(payment, result);
    }
}
