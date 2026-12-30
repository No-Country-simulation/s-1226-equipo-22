package app.ecoshop.backend.checkout;

import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.payment.PaymentProvider;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Persistencia del flujo de confirmación de pago y pago tardío (ARCHITECTURE §7.2, §10.4, §15.5).
 *
 * <p>Los métodos se ejecutan dentro de las transacciones que gobierna
 * {@link OrderPaymentTransactionService}; la llamada al proveedor siempre ocurre fuera de ellas.
 */
@Repository
public class OrderPaymentRepository {

    private final JdbcTemplate db;

    public OrderPaymentRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record OrderSnapshot(UUID id, UUID userId, String status, String country, String currency,
            BigDecimal total, Instant expiredAt, Instant createdAt) {}

    public record RefundOperation(String status, String providerRefundId) {}

    private record BrandShipping(UUID brandId, BigDecimal subtotal, BigDecimal rate, BigDecimal freeOver) {}

    public Optional<OrderSnapshot> find(UUID orderId) {
        return db.query("""
                SELECT id, user_id, status, country, currency, total, expired_at, created_at
                FROM orders WHERE id = ?
                """, (rs, n) -> new OrderSnapshot(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("status"), rs.getString("country"),
                rs.getString("currency"), rs.getBigDecimal("total"), timestamp(rs, "expired_at"),
                timestamp(rs, "created_at")), orderId)
                .stream().findFirst();
    }

    public Optional<String> providerEventResult(PaymentProvider.Payment payment) {
        return db.query("""
                SELECT processing_result FROM provider_events
                WHERE provider = 'MERCADO_PAGO' AND provider_payment_id = ?
                  AND provider_status = ? AND provider_updated_at = ?
                """, (rs, n) -> rs.getString(1), payment.providerPaymentId(), payment.providerStatus(),
                providerUpdatedAt(payment)).stream().findFirst();
    }

    /** Guarda el resultado al final; una notificación duplicada concurrente vuelve a entrar al handler idempotente. */
    public void recordProviderEvent(PaymentProvider.Payment payment, String result) {
        db.update("""
                INSERT INTO provider_events(id, provider, provider_payment_id, provider_status,
                                            provider_updated_at, processing_result)
                VALUES (?, 'MERCADO_PAGO', ?, ?, ?, ?)
                ON CONFLICT (provider, provider_payment_id, provider_status, provider_updated_at) DO UPDATE
                SET processing_result = CASE
                    WHEN provider_events.processing_result = 'PROCESSED' THEN 'PROCESSED'
                    ELSE EXCLUDED.processing_result
                END
                """, UuidV7.generate(), payment.providerPaymentId(), payment.providerStatus(),
                providerUpdatedAt(payment), result);
    }

    public void openRefundAlert(UUID orderId, String errorCode) {
        db.update("""
                INSERT INTO payment_operational_alerts(id, order_id, alert_type, status, details)
                VALUES (?, ?, 'LATE_PAYMENT_REFUND', 'OPEN', jsonb_build_object('error_code', ?))
                ON CONFLICT (order_id, alert_type) DO UPDATE
                SET status = 'OPEN', details = EXCLUDED.details, updated_at = now(), resolved_at = NULL
                """, UuidV7.generate(), orderId, errorCode);
    }

    public void openPaymentAmountMismatchAlert(UUID orderId, String expected, String actual, String paymentId) {
        db.update("""
                INSERT INTO payment_operational_alerts(id, order_id, alert_type, status, details)
                VALUES (?, ?, 'PAYMENT_AMOUNT_MISMATCH', 'OPEN',
                        jsonb_build_object('expected_amount', ?, 'provider_amount', ?, 'provider_payment_id', ?))
                ON CONFLICT (order_id, alert_type) DO UPDATE
                SET status = 'OPEN', details = EXCLUDED.details, updated_at = now(), resolved_at = NULL
                """, UuidV7.generate(), orderId, expected, actual, paymentId);
    }

    public void resolveOperationalAlert(UUID orderId, String alertType) {
        db.update("""
                UPDATE payment_operational_alerts
                SET status = 'RESOLVED', updated_at = now(), resolved_at = now()
                WHERE order_id = ? AND alert_type = ? AND status = 'OPEN'
                """, orderId, alertType);
    }

    /** Bloquea la fila del pedido y devuelve su estado para aplicar la transición solo hacia adelante. */
    public Optional<String> lockStatus(UUID orderId) {
        return db.query("SELECT status FROM orders WHERE id = ? FOR UPDATE",
                (rs, n) -> rs.getString(1), orderId).stream().findFirst();
    }

    public void markPaymentApproved(UUID orderId, String providerPaymentId, String method) {
        db.update("""
                UPDATE payments SET status = 'APPROVED', provider_payment_id = ?, method = ?,
                       approved_at = now(), updated_at = now()
                WHERE order_id = ? AND status = 'PENDING'
                """, providerPaymentId, method, orderId);
    }

    /** Crea un renglón de entrega por marca del pedido; la repetición no duplica (§7.3). */
    public void insertFulfillments(UUID orderId) {
        List<BrandShipping> brands = db.query("""
                SELECT oi.brand_id, sum(oi.line_total) AS subtotal, sr.amount AS rate, sr.free_over
                FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                LEFT JOIN shipping_rates sr ON sr.brand_id = oi.brand_id AND sr.country = o.country
                WHERE oi.order_id = ?
                GROUP BY oi.brand_id, sr.amount, sr.free_over
                ORDER BY oi.brand_id
                """, (rs, n) -> new BrandShipping(rs.getObject("brand_id", UUID.class),
                rs.getBigDecimal("subtotal"), rs.getBigDecimal("rate"), rs.getBigDecimal("free_over")), orderId);
        for (BrandShipping brand : brands) {
            BigDecimal shipping = brand.rate() == null ? null
                    : CheckoutPricing.brandShipping(brand.subtotal(), brand.rate(), brand.freeOver());
            db.update("""
                    INSERT INTO order_fulfillments(id, order_id, brand_id, status, shipping_cost)
                    VALUES (?, ?, ?, 'PENDING', ?)
                    ON CONFLICT (order_id, brand_id) DO NOTHING
                    """, UuidV7.generate(), orderId, brand.brandId(), shipping);
        }
    }

    public Optional<RefundOperation> refundOperation(UUID orderId) {
        return db.query("SELECT status, provider_refund_id FROM refund_operations WHERE order_id = ?",
                (rs, n) -> new RefundOperation(rs.getString(1), rs.getString(2)), orderId).stream().findFirst();
    }

    /** Registra el reembolso total pendiente. La clave única por pedido evita un segundo reembolso. */
    public void requestRefund(UUID orderId, String idempotencyKey) {
        db.update("""
                INSERT INTO refund_operations(id, order_id, payment_id, idempotency_key, status, attempts)
                SELECT ?, ?, p.id, ?, 'REQUESTED', 1 FROM payments p WHERE p.order_id = ?
                ON CONFLICT (order_id) DO NOTHING
                """, UuidV7.generate(), orderId, idempotencyKey, orderId);
    }

    public void confirmRefund(UUID orderId, String providerRefundId) {
        db.update("""
                UPDATE refund_operations SET status = 'CONFIRMED', provider_refund_id = ?, updated_at = now()
                WHERE order_id = ?
                """, providerRefundId, orderId);
        db.update("UPDATE payments SET status = 'REFUNDED', updated_at = now() WHERE order_id = ?", orderId);
    }

    /**
     * Conserva el reembolso en REQUESTED para reintentarlo cuando el proveedor no confirma ni rechaza
     * (fallo transitorio, timeout o respuesta en proceso), registrando el error (§10.4).
     */
    public void markRefundError(UUID orderId, String errorCode) {
        db.update("""
                UPDATE refund_operations SET attempts = attempts + 1, last_error_code = ?, updated_at = now()
                WHERE order_id = ? AND status = 'REQUESTED'
                """, errorCode, orderId);
    }

    /**
     * Cierra el reembolso como FAILED cuando el proveedor lo rechaza de forma definitiva; no se vuelve a
     * solicitar automáticamente y el pago no se marca como reembolsado (§10.4).
     */
    public void rejectRefund(UUID orderId, String errorCode) {
        db.update("""
                UPDATE refund_operations SET status = 'FAILED', attempts = attempts + 1,
                       last_error_code = ?, updated_at = now()
                WHERE order_id = ? AND status = 'REQUESTED'
                """, errorCode, orderId);
    }

    /** Reabre únicamente un rechazo FAILED cuando una sincronización explícita inicia otro intento. */
    public void retryRefund(UUID orderId) {
        db.update("""
                UPDATE refund_operations SET status = 'REQUESTED', attempts = attempts + 1,
                       last_error_code = NULL, updated_at = now()
                WHERE order_id = ? AND status = 'FAILED'
                """, orderId);
    }

    public void setRefundReason(UUID orderId, String reason) {
        db.update("UPDATE orders SET refund_reason = ?, updated_at = now() WHERE id = ?", reason, orderId);
    }

    private static Instant timestamp(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime providerUpdatedAt(PaymentProvider.Payment payment) {
        return OffsetDateTime.ofInstant(payment.providerUpdatedAt(), ZoneOffset.UTC);
    }
}
