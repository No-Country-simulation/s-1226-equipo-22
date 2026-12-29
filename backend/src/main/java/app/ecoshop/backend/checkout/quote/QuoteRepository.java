package app.ecoshop.backend.checkout.quote;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class QuoteRepository {
    private final JdbcTemplate jdbc;

    public QuoteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<QuoteModels.Sku> sku(UUID id, String country) {
        return jdbc.query("""
                SELECT s.id, p.id AS product_id, p.brand_id, s.active, p.status,
                       pr.amount, pr.currency, s.stock_on_hand - s.stock_reserved AS available,
                       r.amount AS shipping, r.free_over, i.footprint_kg_co2e,
                       i.baseline_kg_co2e, i.factor_set_version
                FROM product_skus s
                JOIN products p ON p.id = s.product_id
                JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
                LEFT JOIN product_prices pr ON pr.sku_id = s.id AND pr.country = ?
                LEFT JOIN shipping_rates r ON r.brand_id = p.brand_id AND r.country = ?
                LEFT JOIN product_impact i ON i.product_id = p.id AND i.country = ?
                WHERE s.id = ?
                """, (rs, n) -> new QuoteModels.Sku(
                rs.getObject("id", UUID.class), rs.getObject("product_id", UUID.class),
                rs.getObject("brand_id", UUID.class), rs.getBoolean("active"), rs.getString("status"),
                rs.getBigDecimal("amount"), rs.getString("currency"), rs.getInt("available"),
                rs.getBigDecimal("shipping"), rs.getBigDecimal("free_over"),
                rs.getBigDecimal("footprint_kg_co2e"), rs.getBigDecimal("baseline_kg_co2e"),
                rs.getString("factor_set_version")), country, country, country, id).stream().findFirst();
    }

    public Optional<QuoteModels.Address> address(UUID id) {
        return jdbc.query("""
                SELECT a.id, u.auth_subject, a.country
                FROM addresses a JOIN users u ON u.id = a.user_id AND u.deleted_at IS NULL
                WHERE a.id = ?
                """, (rs, n) -> new QuoteModels.Address(rs.getObject("id", UUID.class),
                rs.getString("auth_subject"), rs.getString("country")), id).stream().findFirst();
    }
}
