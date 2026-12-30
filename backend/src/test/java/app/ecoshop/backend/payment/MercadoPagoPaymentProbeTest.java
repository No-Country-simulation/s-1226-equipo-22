package app.ecoshop.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.inventory.ReservationPaymentProbe;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Consulta al proveedor antes de vencer una reserva (ARCHITECTURE §11.3).
 *
 * <p>Si no hay pagos, la reserva se puede liberar; un pago pendiente con comprobante en efectivo
 * extiende la reserva hasta su fecha; un pago aprobado o pendiente se deja para la conciliación.
 */
class MercadoPagoPaymentProbeTest {

    private final MercadoPagoAdapter adapter = mock(MercadoPagoAdapter.class);
    private final UUID orderId = UUID.randomUUID();
    private final MercadoPagoPaymentProbe probe = new MercadoPagoPaymentProbe(adapter,
            new PaymentProperties("TEST-TOKEN", "secret", null, null, null, 5));

    private MercadoPagoAdapter.PaymentResponse payment(String status, String type, OffsetDateTime expires) {
        return new MercadoPagoAdapter.PaymentResponse(1L, status, "visa", type, new BigDecimal("778.00"),
                expires, orderId.toString());
    }

    @Test
    void noPaymentsAllowsReleasingTheReservation() {
        when(adapter.searchPayments(orderId.toString())).thenReturn(List.of());

        assertThat(probe.inspect(orderId, "MX"))
                .isEqualTo(new ReservationPaymentProbe.Result(ReservationPaymentProbe.State.NO_PAYMENT, null));
    }

    @Test
    void approvedPaymentIsLeftForReconciliation() {
        when(adapter.searchPayments(orderId.toString()))
                .thenReturn(List.of(payment("approved", "credit_card", null)));

        assertThat(probe.inspect(orderId, "MX").state()).isEqualTo(ReservationPaymentProbe.State.OTHER);
    }

    @Test
    void pendingCashExtendsUntilItsExpiration() {
        Instant expires = Instant.now().plusSeconds(3600);
        when(adapter.searchPayments(orderId.toString())).thenReturn(List.of(
                payment("pending", "ticket", OffsetDateTime.ofInstant(expires, ZoneOffset.UTC))));

        var result = probe.inspect(orderId, "MX");

        assertThat(result.state()).isEqualTo(ReservationPaymentProbe.State.PENDING_CASH);
        assertThat(result.cashExpiresAt()).isEqualTo(expires);
    }

    @Test
    void pendingWithoutCashIsLeftPending() {
        when(adapter.searchPayments(orderId.toString()))
                .thenReturn(List.of(payment("pending", "credit_card", null)));

        assertThat(probe.inspect(orderId, "MX"))
                .isEqualTo(new ReservationPaymentProbe.Result(ReservationPaymentProbe.State.PENDING, null));
    }

    @Test
    void unconfiguredProbeFailsSoTheReservationIsKept() {
        var unconfigured = new MercadoPagoPaymentProbe(adapter,
                new PaymentProperties(null, null, null, null, null, 5));

        assertThatThrownBy(() -> unconfigured.inspect(orderId, "MX"))
                .isInstanceOf(PaymentProviderException.class);
    }
}
