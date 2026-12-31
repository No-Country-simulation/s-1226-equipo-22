package app.ecoshop.backend.payment;

import java.time.Instant;
import java.util.List;

/**
 * Puerto de pagos (ARCHITECTURE §10.1). El negocio depende de esta interfaz, nunca de Mercado Pago
 * de forma directa; una pasarela adicional solo agrega un adaptador.
 *
 * <p>Checkout Pro con redirección: los datos de tarjeta nunca tocan nuestros sistemas.
 */
public interface PaymentProvider {

    record CheckoutItem(String title, int quantity, String unitPrice) {}

    /** Solicitud de preferencia. {@code externalReference} es el identificador del pedido y la clave de idempotencia. */
    record CheckoutRequest(
            String externalReference,
            String country,
            String currency,
            String amount,
            String buyerEmail,
            List<CheckoutItem> items,
            Instant expiresAt) {}

    record CheckoutResult(String preferenceId, String redirectUrl) {}

    record Payment(String providerPaymentId, String providerStatus, String method, String amount,
            String externalReference, Instant providerUpdatedAt) {
        public Payment(String providerPaymentId, String providerStatus, String method, String amount) {
            this(providerPaymentId, providerStatus, method, amount, null, null);
        }
    }

    record RefundRequest(String providerPaymentId, String amount, String idempotencyKey) {}

    record RefundResult(String providerRefundId, String providerStatus) {}

    /** Datos crudos del webhook necesarios para verificar la firma HMAC-SHA256 (§10.4). */
    record WebhookRequest(String dataId, String requestId, String signature) {}

    CheckoutResult createCheckout(CheckoutRequest request);

    Payment getPayment(String providerPaymentId);

    /** Pagos registrados para una referencia externa (el pedido). Usado por sync y conciliación (§10.5). */
    List<Payment> findPayments(String externalReference);

    RefundResult refund(RefundRequest request);

    boolean verifyWebhook(WebhookRequest request);
}
