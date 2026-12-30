package app.ecoshop.backend.payment;

/**
 * Fallo del proveedor de pagos. Tras agotar la política de resiliencia (ARCHITECTURE §18.2) se clasifica
 * para decidir la compensación: un rechazo {@link Failure#DEFINITIVE} (por ejemplo un {@code 4xx} de
 * Mercado Pago) permite cancelar el pedido y liberar la reserva, mientras que un fallo
 * {@link Failure#AMBIGUOUS} (timeout, error de conexión, {@code 5xx} o respuesta ilegible) conserva el
 * pedido {@code PENDING_PAYMENT} porque la preferencia pudo crearse y la repetición con la misma clave
 * la reintenta (§18.3.6). En ambos casos, la respuesta al cliente es {@code 502 PAYMENT_PROVIDER_ERROR}.
 */
public class PaymentProviderException extends RuntimeException {

    /** Naturaleza del fallo: si el efecto en el proveedor es definitivo o indeterminado. */
    public enum Failure { DEFINITIVE, AMBIGUOUS }

    private final Failure failure;

    public PaymentProviderException(String message) {
        this(message, null, Failure.AMBIGUOUS);
    }

    public PaymentProviderException(String message, Throwable cause) {
        this(message, cause, Failure.AMBIGUOUS);
    }

    public PaymentProviderException(String message, Throwable cause, Failure failure) {
        super(message, cause);
        this.failure = failure == null ? Failure.AMBIGUOUS : failure;
    }

    public Failure failure() {
        return failure;
    }

    /** {@code true} solo cuando el proveedor rechazó la operación sin dejar efectos que reintentar. */
    public boolean isDefinitive() {
        return failure == Failure.DEFINITIVE;
    }
}
