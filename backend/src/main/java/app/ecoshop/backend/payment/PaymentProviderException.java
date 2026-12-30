package app.ecoshop.backend.payment;

/**
 * Fallo del proveedor de pagos. Tras agotar la política de resiliencia (ARCHITECTURE §18.2) es
 * definitivo y se traduce a {@code 502 PAYMENT_PROVIDER_ERROR}.
 */
public class PaymentProviderException extends RuntimeException {

    public PaymentProviderException(String message) {
        super(message);
    }

    public PaymentProviderException(String message, Throwable cause) {
        super(message, cause);
    }
}
