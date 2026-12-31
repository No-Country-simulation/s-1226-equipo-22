package app.ecoshop.backend.checkout;

import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.payment.PaymentProvider;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Persistencia del checkout y ensamblado del pedido canónico (ARCHITECTURE §6.2, §15.5).
 *
 * <p>Los métodos se ejecutan dentro de las transacciones que gobierna {@link CheckoutTransactionService}.
 */
@Repository
public class CheckoutRepository {

    private static final String IMPACT_NOTE =
            "Estimado frente a un producto de referencia de la categoría";

    private final JdbcTemplate db;
    private final ObjectMapper json;

    public CheckoutRepository(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    public record SkuSnapshot(
            UUID productId, UUID brandId, String name, String skuAttributes,
            BigDecimal footprint, BigDecimal baseline, String impactLevel) {}

    public record NewLine(
            UUID skuId, UUID productId, UUID brandId, String name, String skuAttributes,
            int quantity, BigDecimal unitPrice, BigDecimal lineTotal,
            BigDecimal footprintUnit, BigDecimal baseline, String impactLevel) {}

    public record Idempotency(String requestHash, String snapshot) {}

    public record PreferenceSource(
            String country, String currency, BigDecimal total, Instant expiresAt,
            List<PaymentProvider.CheckoutItem> items) {}

    public Optional<SkuSnapshot> sku(UUID skuId, String country) {
        return db.query("""
                SELECT p.id AS product_id, p.brand_id, p.name, s.attributes,
                       i.footprint_kg_co2e, i.baseline_kg_co2e, i.level
                FROM product_skus s
                JOIN products p ON p.id = s.product_id
                LEFT JOIN product_impact i ON i.product_id = p.id AND i.country = ?
                WHERE s.id = ?
                """, (rs, n) -> new SkuSnapshot(
                rs.getObject("product_id", UUID.class), rs.getObject("brand_id", UUID.class),
                rs.getString("name"), rs.getString("attributes"), rs.getBigDecimal("footprint_kg_co2e"),
                rs.getBigDecimal("baseline_kg_co2e"), rs.getString("level")),
                country, skuId).stream().findFirst();
    }

    /** Bloquea las filas de catálogo y comprueba que la cotización siga vigente hasta confirmar la reserva. */
    public boolean lockAndValidateCatalog(List<NewLine> lines, String country, String currency) {
        for (NewLine line : lines) {
            List<BigDecimal> prices = db.query("""
                    SELECT pr.amount
                    FROM product_skus s
                    JOIN products p ON p.id = s.product_id AND p.status = 'ACTIVE'
                    JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
                    JOIN product_prices pr ON pr.sku_id = s.id
                    WHERE s.id = ? AND s.active AND pr.country = ? AND pr.currency = ?
                    FOR SHARE OF s, p, b, pr
                    """, (rs, n) -> rs.getBigDecimal(1), line.skuId(), country, currency);
            if (prices.size() != 1 || prices.get(0).compareTo(line.unitPrice()) != 0) {
                return false;
            }
        }
        return true;
    }

    public Optional<Idempotency> findIdempotency(UUID userId, String key) {
        return db.query("""
                SELECT request_hash, response_snapshot::text AS snapshot
                FROM idempotency_keys WHERE user_id = ? AND key = ?
                """, (rs, n) -> new Idempotency(rs.getString("request_hash"), rs.getString("snapshot")),
                userId, key).stream().findFirst();
    }

    public void insertIdempotency(UUID id, String key, UUID userId, String requestHash,
            String snapshot, Instant expiresAt) {
        db.update("""
                INSERT INTO idempotency_keys(id, key, user_id, request_hash, response_snapshot, expires_at)
                VALUES (?, ?, ?, ?, ?::jsonb, ?)
                """, id, key, userId, requestHash, snapshot, Timestamp.from(expiresAt));
    }

    public void updateSnapshot(UUID userId, String key, String snapshot) {
        db.update("""
                UPDATE idempotency_keys SET response_snapshot = ?::jsonb WHERE user_id = ? AND key = ?
                """, snapshot, userId, key);
    }

    public void insertOrder(UUID id, UUID userId, String country, String currency, BigDecimal itemsTotal,
            BigDecimal shippingTotal, BigDecimal total, CheckoutModels.ShippingAddress shippingAddress,
            BigDecimal footprint, BigDecimal avoided, String factorVersion) {
        db.update("""
                INSERT INTO orders(id, user_id, country, currency, status, items_total, shipping_total,
                                   total, shipping_address, impact_footprint_kg_co2e,
                                   impact_avoided_kg_co2e, factor_set_version)
                VALUES (?, ?, ?, ?, 'PENDING_PAYMENT', ?, ?, ?, ?::jsonb, ?, ?, ?)
                """, id, userId, country, currency, itemsTotal, shippingTotal, total,
                write(shippingAddress), footprint, avoided, factorVersion);
    }

    public void insertItems(UUID orderId, List<NewLine> lines) {
        for (NewLine line : lines) {
            db.update("""
                    INSERT INTO order_items(id, order_id, sku_id, product_id, brand_id, name,
                                            sku_attributes, quantity, unit_price, line_total,
                                            footprint_kg_co2e_unit, baseline_kg_co2e, impact_level)
                    VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)
                    """, UuidV7.generate(), orderId, line.skuId(), line.productId(), line.brandId(),
                    line.name(), line.skuAttributes(), line.quantity(), line.unitPrice(),
                    line.lineTotal(), line.footprintUnit(), line.baseline(), line.impactLevel());
        }
    }

    public void insertPayment(UUID orderId, String preferenceId, BigDecimal amount, String redirectUrl) {
        db.update("""
                INSERT INTO payments(id, order_id, provider, status, provider_preference_id, amount,
                                     preference_redirect_url)
                VALUES (?, ?, 'MERCADO_PAGO', 'PENDING', ?, ?, ?)
                """, UuidV7.generate(), orderId, preferenceId, amount, redirectUrl);
    }

    public Optional<String> orderStatus(UUID orderId) {
        return db.query("SELECT status FROM orders WHERE id = ?",
                (rs, n) -> rs.getString(1), orderId).stream().findFirst();
    }

    public void updateOrderStatus(UUID orderId, String status) {
        db.update("UPDATE orders SET status = ?, updated_at = now() WHERE id = ?", status, orderId);
    }

    public boolean paymentExists(UUID orderId) {
        return !db.query("SELECT 1 FROM payments WHERE order_id = ?",
                (rs, n) -> rs.getInt(1), orderId).isEmpty();
    }

    public Optional<PreferenceSource> preferenceSource(UUID orderId) {
        var order = db.query("""
                SELECT country, currency, total, reservation_expires_at FROM orders WHERE id = ?
                """, (rs, n) -> new Object[] {rs.getString("country"), rs.getString("currency"),
                rs.getBigDecimal("total"), timestamp(rs, "reservation_expires_at")}, orderId)
                .stream().findFirst();
        if (order.isEmpty()) {
            return Optional.empty();
        }
        Object[] row = order.get();
        List<PaymentProvider.CheckoutItem> items = db.query("""
                SELECT name, quantity, unit_price FROM order_items
                WHERE order_id = ? ORDER BY created_at, id
                """, (rs, n) -> new PaymentProvider.CheckoutItem(
                rs.getString("name"), rs.getInt("quantity"), money(rs.getBigDecimal("unit_price"))), orderId);
        return Optional.of(new PreferenceSource((String) row[0], (String) row[1], (BigDecimal) row[2],
                (Instant) row[3], items));
    }

    public Optional<CheckoutModels.Response> read(UUID orderId) {
        var header = db.query("""
                SELECT id, order_number, status, country, currency, items_total, shipping_total, total,
                       shipping_address::text AS shipping_address, impact_footprint_kg_co2e,
                       impact_avoided_kg_co2e, factor_set_version, reservation_expires_at,
                       created_at, updated_at
                FROM orders WHERE id = ?
                """, (rs, n) -> new Header(
                rs.getObject("id", UUID.class), rs.getString("order_number"), rs.getString("status"),
                rs.getString("country"), rs.getString("currency"), rs.getBigDecimal("items_total"),
                rs.getBigDecimal("shipping_total"), rs.getBigDecimal("total"),
                rs.getString("shipping_address"), rs.getBigDecimal("impact_footprint_kg_co2e"),
                rs.getBigDecimal("impact_avoided_kg_co2e"), rs.getString("factor_set_version"),
                timestamp(rs, "reservation_expires_at"), timestamp(rs, "created_at"),
                timestamp(rs, "updated_at")), orderId).stream().findFirst();
        if (header.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(assemble(header.get()));
    }

    /** Lista únicamente pedidos del cliente, del más reciente al más antiguo. */
    public List<CheckoutModels.Response> readAllForUser(UUID userId, int limit, long offset) {
        List<Header> headers = db.query("""
                SELECT id, order_number, status, country, currency, items_total, shipping_total, total,
                       shipping_address::text AS shipping_address, impact_footprint_kg_co2e,
                       impact_avoided_kg_co2e, factor_set_version, reservation_expires_at,
                       created_at, updated_at
                FROM orders WHERE user_id = ? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?
                """, (rs, n) -> header(rs), userId, limit, offset);
        return headers.stream().map(this::assemble).toList();
    }

    /** Resuelve el detalle dentro del filtro de propietario para no revelar pedidos ajenos. */
    public Optional<CheckoutModels.Response> readForUser(UUID orderId, UUID userId) {
        return db.query("""
                SELECT id, order_number, status, country, currency, items_total, shipping_total, total,
                       shipping_address::text AS shipping_address, impact_footprint_kg_co2e,
                       impact_avoided_kg_co2e, factor_set_version, reservation_expires_at,
                       created_at, updated_at
                FROM orders WHERE id = ? AND user_id = ?
                """, (rs, n) -> header(rs), orderId, userId).stream()
                .findFirst().map(this::assemble);
    }

    public String serialize(CheckoutModels.Response response) {
        return write(response);
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("No se pudo serializar el pedido", ex);
        }
    }

    /** Extrae el pedido del marcador en vuelo; vacío si la instantánea ya es una respuesta final. */
    public Optional<UUID> snapshotOrderId(String snapshot) {
        Map<String, Object> node = parseMap(snapshot);
        if (node == null || node.containsKey("order_number") || !node.containsKey("order_id")) {
            return Optional.empty();
        }
        return Optional.of(UUID.fromString(String.valueOf(node.get("order_id"))));
    }

    /** Devuelve la respuesta final almacenada, si la instantánea ya se completó. */
    public Optional<CheckoutModels.Response> snapshotResponse(String snapshot) {
        Map<String, Object> node = parseMap(snapshot);
        if (node == null || !node.containsKey("order_number")) {
            return Optional.empty();
        }
        try {
            return Optional.of(json.readValue(snapshot, CheckoutModels.Response.class));
        } catch (JacksonException ex) {
            return Optional.empty();
        }
    }

    private CheckoutModels.Response assemble(Header header) {
        List<CheckoutModels.Item> items = db.query("""
                SELECT sku_id, product_id, brand_id, name, sku_attributes::text AS sku_attributes,
                       quantity, unit_price, line_total, footprint_kg_co2e_unit, impact_level
                FROM order_items WHERE order_id = ? ORDER BY created_at, id
                """, (rs, n) -> new CheckoutModels.Item(
                rs.getObject("sku_id", UUID.class), rs.getObject("product_id", UUID.class),
                rs.getObject("brand_id", UUID.class), rs.getString("name"),
                parseValue(rs.getString("sku_attributes")), rs.getInt("quantity"),
                money(rs.getBigDecimal("unit_price")), money(rs.getBigDecimal("line_total")),
                impact(rs.getBigDecimal("footprint_kg_co2e_unit")), rs.getString("impact_level")),
                header.id());
        var payment = db.query("""
                SELECT provider, status, method, approved_at, preference_redirect_url
                FROM payments WHERE order_id = ? ORDER BY created_at DESC LIMIT 1
                """, (rs, n) -> new CheckoutModels.Payment(
                rs.getString("provider"), rs.getString("status"), rs.getString("method"),
                timestamp(rs, "approved_at"),
                "PENDING_PAYMENT".equals(header.status()) ? rs.getString("preference_redirect_url") : null),
                header.id()).stream().findFirst().orElse(null);
        List<CheckoutModels.Fulfillment> fulfillments = db.query("""
                SELECT f.id, f.brand_id, b.name, f.status, f.tracking_code, f.shipping_cost
                FROM order_fulfillments f JOIN brands b ON b.id = f.brand_id
                WHERE f.order_id = ? ORDER BY f.created_at, f.id
                """, (rs, n) -> new CheckoutModels.Fulfillment(
                rs.getObject("id", UUID.class), rs.getObject("brand_id", UUID.class), rs.getString("name"),
                rs.getString("status"), rs.getString("tracking_code"),
                money(rs.getBigDecimal("shipping_cost"))), header.id());
        var totals = new CheckoutModels.Totals(money(header.itemsTotal()), money(header.shippingTotal()),
                money(header.total()));
        var impact = new CheckoutModels.ImpactSummary(impact(header.footprint()),
                impact(header.avoided()), IMPACT_NOTE, header.factorVersion());
        return new CheckoutModels.Response(header.id(), header.orderNumber(), header.status(),
                header.country(), header.currency(), items, totals, payment, fulfillments, impact,
                shippingAddress(header.shippingAddress()), header.reservationExpiresAt(),
                header.createdAt(), header.updatedAt());
    }

    private static Header header(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Header(
                rs.getObject("id", UUID.class), rs.getString("order_number"), rs.getString("status"),
                rs.getString("country"), rs.getString("currency"), rs.getBigDecimal("items_total"),
                rs.getBigDecimal("shipping_total"), rs.getBigDecimal("total"),
                rs.getString("shipping_address"), rs.getBigDecimal("impact_footprint_kg_co2e"),
                rs.getBigDecimal("impact_avoided_kg_co2e"), rs.getString("factor_set_version"),
                timestamp(rs, "reservation_expires_at"), timestamp(rs, "created_at"),
                timestamp(rs, "updated_at"));
    }

    private CheckoutModels.ShippingAddress shippingAddress(String value) {
        Map<String, Object> node = parseMap(value);
        if (node == null) {
            return null;
        }
        return new CheckoutModels.ShippingAddress(
                text(node, "recipient_name"), text(node, "line1"), text(node, "line2"),
                text(node, "city"), text(node, "state_region"), text(node, "postal_code"),
                text(node, "phone"));
    }

    private Map<String, Object> parseMap(String value) {
        if (value == null) {
            return null;
        }
        try {
            return json.readValue(value, new TypeReference<Map<String, Object>>() {});
        } catch (JacksonException ex) {
            return null;
        }
    }

    private Object parseValue(String value) {
        if (value == null) {
            return null;
        }
        try {
            return json.readValue(value, Object.class);
        } catch (JacksonException ex) {
            return null;
        }
    }

    private static String text(Map<String, Object> node, String field) {
        Object value = node.get(field);
        return value == null ? null : String.valueOf(value);
    }

    private static Instant timestamp(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String impact(BigDecimal value) {
        return value == null ? null
                : value.setScale(3, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private record Header(
            UUID id, String orderNumber, String status, String country, String currency,
            BigDecimal itemsTotal, BigDecimal shippingTotal, BigDecimal total, String shippingAddress,
            BigDecimal footprint, BigDecimal avoided, String factorVersion, Instant reservationExpiresAt,
            Instant createdAt, Instant updatedAt) {}
}
