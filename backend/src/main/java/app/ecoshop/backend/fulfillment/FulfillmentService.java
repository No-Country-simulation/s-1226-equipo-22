package app.ecoshop.backend.fulfillment;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operaciones de envío limitadas a las marcas de la identidad autenticada. */
@Service
public class FulfillmentService {
    public record Line(UUID skuId, UUID productId, UUID brandId, String name, int quantity) {}
    public record Shipment(UUID id, UUID brandId, String brandName, String status, String trackingCode) {}
    public record Order(UUID id, String orderNumber, String status, List<Line> items, Shipment fulfillment) {}
    public record Update(String status, String trackingCode) {}
    private record Header(UUID orderId, String number, String orderStatus, Shipment shipment) {}

    private final CurrentUserProvider identity;
    private final UserRepository users;
    private final JdbcTemplate db;
    private final AuditService audit;

    public FulfillmentService(CurrentUserProvider identity, UserRepository users, JdbcTemplate db, AuditService audit) {
        this.identity = identity;
        this.users = users;
        this.db = db;
        this.audit = audit;
    }

    private UUID requireMember() {
        var subject = identity.requireCurrentUser().subject();
        UUID id = users.findByAuthSubject(subject).orElseThrow(FulfillmentService::forbidden).id();
        if (db.queryForObject("SELECT count(*) FROM brand_members WHERE user_id = ?", Integer.class, id) == 0)
            throw forbidden();
        return id;
    }

    private static final String HEADERS = """
            SELECT o.id AS order_id, o.order_number, o.status AS order_status, f.id,
                   f.brand_id, b.name AS brand_name, f.status, f.tracking_code
            FROM order_fulfillments f JOIN orders o ON o.id = f.order_id
            JOIN brands b ON b.id = f.brand_id
            JOIN brand_members m ON m.brand_id = f.brand_id AND m.user_id = ?
            """;

    @Transactional(readOnly = true)
    public List<Order> list() {
        UUID user = requireMember();
        return db.query(HEADERS + " ORDER BY o.created_at DESC, f.id", (rs, n) -> new Header(
                rs.getObject("order_id", UUID.class), rs.getString("order_number"), rs.getString("order_status"),
                new Shipment(rs.getObject("id", UUID.class), rs.getObject("brand_id", UUID.class),
                        rs.getString("brand_name"), rs.getString("status"), rs.getString("tracking_code"))), user)
                .stream().map(h -> new Order(h.orderId(), h.number(), h.orderStatus(),
                        lines(h.orderId(), h.shipment().brandId()), h.shipment())).toList();
    }

    private List<Line> lines(UUID order, UUID brand) {
        return db.query("""
                SELECT sku_id, product_id, brand_id, name, quantity FROM order_items
                WHERE order_id = ? AND brand_id = ? ORDER BY created_at, id
                """, (rs, n) -> new Line(rs.getObject("sku_id", UUID.class),
                rs.getObject("product_id", UUID.class), rs.getObject("brand_id", UUID.class),
                rs.getString("name"), rs.getInt("quantity")), order, brand);
    }

    static boolean allowed(String from, String to) {
        return ("PENDING".equals(from) && "PROCESSING".equals(to))
                || ("PROCESSING".equals(from) && "SHIPPED".equals(to))
                || ("SHIPPED".equals(from) && "DELIVERED".equals(to));
    }

    @Transactional
    public Shipment update(UUID id, Update request) {
        UUID user = requireMember();
        // El bloqueo serializa los cambios concurrentes del envío y del pedido.
        Header current = db.query(HEADERS + " WHERE f.id = ? FOR UPDATE OF f, o", (rs, n) -> new Header(
                rs.getObject("order_id", UUID.class), rs.getString("order_number"), rs.getString("order_status"),
                new Shipment(rs.getObject("id", UUID.class), rs.getObject("brand_id", UUID.class),
                        rs.getString("brand_name"), rs.getString("status"), rs.getString("tracking_code"))), user, id)
                .stream().findFirst().orElseThrow(() -> new ApiException(
                        ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "Shipment not found."));
        if (request == null || !allowed(current.shipment().status(), request.status())
                || !"PAID".equals(current.orderStatus())) {
            throw new ApiException(ErrorCode.INVALID_FULFILLMENT_TRANSITION, HttpStatus.CONFLICT,
                    "Invalid shipment transition.");
        }
        if (request.trackingCode() != null && !"SHIPPED".equals(request.status()))
            throw new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST, "Tracking is only accepted when shipped.");
        String tracking = request.trackingCode() == null ? current.shipment().trackingCode() : request.trackingCode().trim();
        db.update("UPDATE order_fulfillments SET status = ?, tracking_code = ?, updated_at = now() WHERE id = ?",
                request.status(), tracking, id);
        audit.record(user, "FULFILLMENT_UPDATED", "ORDER_FULFILLMENT", id,
                Map.of("previous", current.shipment().status(), "status", request.status()));
        return new Shipment(id, current.shipment().brandId(), current.shipment().brandName(), request.status(), tracking);
    }

    private static ApiException forbidden() {
        return new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied.");
    }
}
