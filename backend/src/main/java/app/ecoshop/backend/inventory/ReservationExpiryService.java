package app.ecoshop.backend.inventory;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationExpiryService {
    public record Candidate(UUID orderId, String country, Instant expiresAt) {}

    private final JdbcTemplate db;
    private final InventoryService inventory;

    public ReservationExpiryService(JdbcTemplate db, InventoryService inventory) {
        this.db = db;
        this.inventory = inventory;
    }

    public List<Candidate> due(Instant now) {
        return db.query("""
                select id, country, reservation_expires_at from orders
                where status = 'PENDING_PAYMENT' and reservation_expires_at <= ?
                order by reservation_expires_at, id
                """, (rs, n) -> new Candidate(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getTimestamp(3).toInstant()), Timestamp.from(now));
    }

    /** Revalida el vencimiento después de consultar al proveedor fuera de la transacción. */
    @Transactional
    public void apply(Candidate candidate, ReservationPaymentProbe.Result result, Instant now) {
        var current = db.query("""
                select status, reservation_expires_at from orders where id = ? for update
                """, (rs, n) -> new Object[] {rs.getString(1), rs.getTimestamp(2)}, candidate.orderId());
        if (current.isEmpty()) return;
        Object[] row = current.getFirst();
        if (!"PENDING_PAYMENT".equals(row[0]) || row[1] == null) return;
        Instant expiry = ((Timestamp) row[1]).toInstant();
        if (!expiry.equals(candidate.expiresAt()) || expiry.isAfter(now)) return;
        if (result.state() == ReservationPaymentProbe.State.NO_PAYMENT) {
            inventory.release(candidate.orderId());
            db.update("update orders set status = 'EXPIRED', expired_at = now(), updated_at = now() where id = ?",
                    candidate.orderId());
        } else if (result.state() == ReservationPaymentProbe.State.PENDING_CASH
                && result.cashExpiresAt() != null) {
            Instant extended = result.cashExpiresAt().plusSeconds(3600);
            if (extended.isAfter(now) && extended.isAfter(expiry)) {
                db.update("update stock_reservations set expires_at = ? where order_id = ? and status = 'HELD'",
                        Timestamp.from(extended), candidate.orderId());
                db.update("update orders set reservation_expires_at = ? where id = ?",
                        Timestamp.from(extended), candidate.orderId());
            }
        }
        // Un pago pendiente, aprobado o desconocido queda para la conciliación del proveedor.
    }
}
