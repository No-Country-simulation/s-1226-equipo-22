package app.ecoshop.backend.payment;

import java.util.Optional;

/**
 * Estado del pago (ARCHITECTURE §7.4). Un pedido puede tener varios pagos (reintentos) y pasa a
 * {@code PAID} cuando algún pago queda {@code APPROVED}.
 */
public enum PaymentStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED,
    REFUNDED,
    CHARGED_BACK;

    /**
     * Traduce el estado crudo de Mercado Pago a {@link PaymentStatus}. Un estado no mapeado no cambia
     * ningún estado (ARCHITECTURE §7.4), por lo que se devuelve vacío.
     */
    public static Optional<PaymentStatus> fromProvider(String providerStatus) {
        if (providerStatus == null) {
            return Optional.empty();
        }
        return switch (providerStatus) {
            case "pending", "in_process", "authorized" -> Optional.of(PENDING);
            case "approved" -> Optional.of(APPROVED);
            case "rejected" -> Optional.of(REJECTED);
            case "cancelled" -> Optional.of(CANCELLED);
            case "refunded" -> Optional.of(REFUNDED);
            case "charged_back" -> Optional.of(CHARGED_BACK);
            default -> Optional.empty();
        };
    }
}
