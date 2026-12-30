package app.ecoshop.backend.checkout;

import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.payment.PaymentProviderException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Valida la notificación y consulta la fuente de verdad antes de aplicar cualquier cambio. */
@Service
public class PaymentWebhookService {

    private final DemoProperties demo;
    private final PaymentProvider provider;
    private final PaymentWebhookTransactionService transactions;

    public PaymentWebhookService(DemoProperties demo, PaymentProvider provider,
            PaymentWebhookTransactionService transactions) {
        this.demo = demo;
        this.provider = provider;
        this.transactions = transactions;
    }

    public void receive(String country, String dataId, String requestId, String signature, String type) {
        if (country == null || !country.equals(demo.country())) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST,
                    "El país de la notificación no está habilitado.");
        }
        if (!provider.verifyWebhook(new PaymentProvider.WebhookRequest(dataId, requestId, signature))) {
            throw new ApiException(ErrorCode.INVALID_WEBHOOK_SIGNATURE, HttpStatus.UNAUTHORIZED,
                    "La firma de la notificación no es válida.");
        }
        if (!"payment".equalsIgnoreCase(type)) {
            return;
        }

        PaymentProvider.Payment payment = provider.getPayment(dataId);
        if (!dataId.equals(payment.providerPaymentId()) || payment.providerUpdatedAt() == null) {
            throw new PaymentProviderException("Mercado Pago returned incomplete webhook payment data");
        }
        transactions.process(payment);
    }
}
