package app.ecoshop.backend.support;
public final class EmailDeliveryException extends RuntimeException {
    public enum Kind { CONFIGURATION, TRANSIENT, PERMANENT, UNCERTAIN }
    private final Kind kind;
    private final Long retryAfterSeconds;
    public EmailDeliveryException(Kind kind, Long retryAfterSeconds) {
        super("No se pudo confirmar el envío de correo.");
        this.kind = kind;
        this.retryAfterSeconds = retryAfterSeconds;
    }
    public Kind kind() { return kind; }
    public Long retryAfterSeconds() { return retryAfterSeconds; }
}
