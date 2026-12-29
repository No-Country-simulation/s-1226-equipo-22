package app.ecoshop.backend.inventory;

import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Las operaciones se unen a la transacción del pedido cuando el llamador ya tiene una. */
@Service
public class InventoryService {
    private final JdbcTemplate db;
    private final DemoProperties demo;
    private final InventoryProperties properties;

    public InventoryService(JdbcTemplate db, DemoProperties demo, InventoryProperties properties) {
        this.db = db;
        this.demo = demo;
        this.properties = properties;
    }

    public record Stock(int stockOnHand, int stockReserved, int availableQuantity) {}
    private record Order(String status, String country) {}
    private record Line(UUID sku, int quantity, String status) {}

    @Transactional(readOnly = true)
    public Stock stock(UUID sku, String country) {
        requireCountry(country);
        return db.query("""
                select s.stock_on_hand, s.stock_reserved from product_skus s
                join product_prices p on p.sku_id = s.id and p.country = ?
                where s.id = ?
                """, (rs, n) -> new Stock(rs.getInt(1), rs.getInt(2), rs.getInt(1) - rs.getInt(2)),
                country, sku).stream().findFirst().orElseThrow(InventoryService::missing);
    }

    /** Reserva las líneas persistidas del pedido; una repetición conserva la reserva original. */
    @Transactional
    public void reserve(UUID orderId) {
        if (properties.reservationTtlMinutes() <= 0) throw new IllegalStateException("Invalid reservation TTL");
        reserve(orderId, Instant.now().plus(Duration.ofMinutes(properties.reservationTtlMinutes())));
    }

    @Transactional
    public void reserve(UUID orderId, Instant expiresAt) {
        if (expiresAt == null) throw new IllegalArgumentException("expiresAt is required");
        Order order = lockOrder(orderId);
        requireCountry(order.country());
        if (!order.status().equals("PENDING_PAYMENT")) throw invalidState();
        List<Line> existing = reservations(orderId);
        if (!existing.isEmpty()) {
            if (existing.stream().allMatch(line -> line.status().equals("HELD"))) return;
            throw invalidState();
        }
        List<Line> lines = db.query("""
                select sku_id, sum(quantity)::integer from order_items where order_id = ?
                group by sku_id order by sku_id
                """, (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2), "HELD"), orderId);
        if (lines.isEmpty()) throw new IllegalArgumentException("Order has no items");
        hold(orderId, order.country(), lines, expiresAt, false);
        db.update("update orders set reservation_expires_at = ? where id = ?", Timestamp.from(expiresAt), orderId);
    }

    private void hold(UUID orderId, String country, List<Line> lines, Instant expiresAt, boolean rehold) {
        List<Map<String, Object>> insufficient = new ArrayList<>();
        for (Line line : lines) {
            int changed = db.update("""
                    update product_skus s set stock_reserved = stock_reserved + ?
                    where s.id = ? and s.active and s.stock_on_hand - s.stock_reserved >= ?
                    and exists (select 1 from product_prices p where p.sku_id = s.id and p.country = ?)
                    """, line.quantity(), line.sku(), line.quantity(), country);
            if (changed == 0) {
                int available = db.query("""
                        select stock_on_hand - stock_reserved from product_skus where id = ?
                        """, (rs, n) -> rs.getInt(1), line.sku()).stream().findFirst().orElse(0);
                insufficient.add(Map.of("sku_id", line.sku(), "available", available));
            } else if (rehold) {
                db.update("""
                        update stock_reservations set status = 'HELD', expires_at = ?
                        where order_id = ? and sku_id = ? and status = 'RELEASED'
                        """, Timestamp.from(expiresAt), orderId, line.sku());
            } else {
                db.update("""
                        insert into stock_reservations(id, order_id, sku_id, quantity, status, expires_at)
                        values (?, ?, ?, ?, 'HELD', ?)
                        """, UuidV7.generate(), orderId, line.sku(), line.quantity(), Timestamp.from(expiresAt));
            }
        }
        if (!insufficient.isEmpty()) {
            throw new ApiException(ErrorCode.INSUFFICIENT_STOCK, HttpStatus.CONFLICT,
                    "No hay stock suficiente para uno o más productos.", insufficient);
        }
    }

    /** Para el flujo de pago tardío. El llamador debe completar la transición del pedido en la misma transacción. */
    @Transactional
    public void reholdReleased(UUID orderId, Instant expiresAt) {
        if (expiresAt == null) throw new IllegalArgumentException("expiresAt is required");
        Order order = lockOrder(orderId);
        requireCountry(order.country());
        if (!order.status().equals("EXPIRED")) throw invalidState();
        List<Line> lines = reservations(orderId);
        if (!lines.isEmpty() && lines.stream().allMatch(line -> line.status().equals("HELD"))) return;
        if (lines.isEmpty() || lines.stream().anyMatch(line -> !line.status().equals("RELEASED"))) {
            throw invalidState();
        }
        hold(orderId, order.country(), lines, expiresAt, true);
    }

    /** Debe ejecutarse junto con el cambio de estado del pedido. */
    @Transactional
    public void consume(UUID orderId) {
        transition(orderId, "CONSUMED");
    }

    /** Debe ejecutarse junto con el cambio a CANCELLED o EXPIRED. */
    @Transactional
    public void release(UUID orderId) {
        transition(orderId, "RELEASED");
    }

    private void transition(UUID orderId, String target) {
        lockOrder(orderId);
        List<Line> lines = reservations(orderId);
        if (lines.isEmpty()) throw invalidState();
        if (lines.stream().allMatch(line -> line.status().equals(target))) return;
        if (lines.stream().anyMatch(line -> !line.status().equals("HELD"))) throw invalidState();
        for (Line line : lines) {
            int changed = target.equals("CONSUMED")
                    ? db.update("""
                            update product_skus set stock_on_hand = stock_on_hand - ?,
                            stock_reserved = stock_reserved - ? where id = ? and stock_reserved >= ?
                            """, line.quantity(), line.quantity(), line.sku(), line.quantity())
                    : db.update("""
                            update product_skus set stock_reserved = stock_reserved - ?
                            where id = ? and stock_reserved >= ?
                            """, line.quantity(), line.sku(), line.quantity());
            if (changed != 1) throw invalidState();
        }
        db.update("update stock_reservations set status = ? where order_id = ? and status = 'HELD'",
                target, orderId);
        db.update("update orders set reservation_expires_at = null where id = ?", orderId);
    }

    private Order lockOrder(UUID id) {
        return db.query("select status, country from orders where id = ? for update",
                (rs, n) -> new Order(rs.getString(1), rs.getString(2)), id)
                .stream().findFirst().orElseThrow(InventoryService::missing);
    }

    private List<Line> reservations(UUID id) {
        return db.query("""
                select sku_id, quantity, status from stock_reservations
                where order_id = ? order by sku_id
                """, (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3)), id);
    }

    private void requireCountry(String country) {
        if (country == null || !country.equals(demo.country())) {
            throw new ApiException(ErrorCode.COUNTRY_NOT_ENABLED, HttpStatus.UNPROCESSABLE_ENTITY,
                    "El país no está habilitado.");
        }
    }

    static ApiException invalidState() {
        return new ApiException(ErrorCode.INVALID_ORDER_STATE, HttpStatus.CONFLICT, "Estado de reserva inválido.");
    }

    static ApiException missing() {
        return new ApiException(ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "Recurso no encontrado.");
    }
}
