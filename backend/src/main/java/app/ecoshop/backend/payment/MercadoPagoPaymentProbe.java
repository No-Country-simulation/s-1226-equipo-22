package app.ecoshop.backend.payment;

import app.ecoshop.backend.inventory.ReservationPaymentProbe;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Consulta a Mercado Pago antes de liberar una reserva vencida (ARCHITECTURE §11.3).
 *
 * <p>Busca los pagos por la referencia externa del pedido. Si no hay ninguno, la reserva puede
 * liberarse; un pago pendiente con comprobante en efectivo extiende la reserva hasta su fecha; un pago
 * pendiente o aprobado se deja para la conciliación del proveedor. Cualquier fallo se propaga para
 * conservar la reserva y reintentar en la siguiente ejecución.
 */
@Component
public class MercadoPagoPaymentProbe implements ReservationPaymentProbe {

    private static final Set<String> CASH_TYPES = Set.of("TICKET", "ATM");

    private final MercadoPagoAdapter adapter;
    private final PaymentProperties properties;

    public MercadoPagoPaymentProbe(MercadoPagoAdapter adapter, PaymentProperties properties) {
        this.adapter = adapter;
        this.properties = properties;
    }

    @Override
    public Result inspect(UUID orderId, String country) {
        if (!properties.configured()) {
            throw new PaymentProviderException("Mercado Pago credentials are not configured");
        }
        List<MercadoPagoAdapter.PaymentResponse> payments = adapter.searchPayments(orderId.toString());
        if (payments.isEmpty()) {
            return new Result(State.NO_PAYMENT, null);
        }
        if (payments.stream().anyMatch(payment -> "approved".equalsIgnoreCase(payment.status()))) {
            return new Result(State.OTHER, null);
        }
        for (MercadoPagoAdapter.PaymentResponse payment : payments) {
            if ("pending".equalsIgnoreCase(payment.status()) && isCash(payment)
                    && payment.dateOfExpiration() != null) {
                Instant expiresAt = payment.dateOfExpiration().toInstant();
                return new Result(State.PENDING_CASH, expiresAt);
            }
        }
        return new Result(State.PENDING, null);
    }

    private static boolean isCash(MercadoPagoAdapter.PaymentResponse payment) {
        String type = payment.paymentTypeId();
        return type != null && CASH_TYPES.contains(type.toUpperCase(Locale.ROOT));
    }
}
