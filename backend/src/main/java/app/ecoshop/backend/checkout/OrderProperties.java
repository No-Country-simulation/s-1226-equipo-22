package app.ecoshop.backend.checkout;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Reglas del flujo de pago tardío (ARCHITECTURE §7.2, §10.4).
 *
 * <p>{@code latePaymentWindowDays} es la ventana, contada desde el vencimiento de la reserva,
 * durante la cual un pago aprobado tardío puede reactivar el pedido reservando el stock de nuevo.
 * Fuera de la ventana, el pago queda para la conciliación del proveedor (#19).
 */
@ConfigurationProperties(prefix = "ecoshop.order")
public record OrderProperties(int latePaymentWindowDays) {}
