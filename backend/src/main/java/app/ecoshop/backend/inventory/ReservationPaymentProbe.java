package app.ecoshop.backend.inventory;

import java.time.Instant;
import java.util.UUID;

/** Contrato para consultar al proveedor antes de vencer una reserva. La integración real corresponde a #18. */
public interface ReservationPaymentProbe {
    enum State { NO_PAYMENT, PENDING_CASH, PENDING, OTHER }

    record Result(State state, Instant cashExpiresAt) {}

    /** Los fallos del proveedor deben propagarse para conservar la reserva y reintentar. */
    Result inspect(UUID orderId, String country);
}
