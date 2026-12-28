package app.ecoshop.backend.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
public class CatalogRepository {
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final ObjectMapper json;

    public CatalogRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.json = json;
    }

    private static final String BASE = """
            FROM products p JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
            JOIN categories c ON c.id = p.category_id
            LEFT JOIN product_impact i ON i.product_id = p.id AND i.country = :country
            WHERE p.status = 'ACTIVE'
            AND EXISTS (SELECT 1 FROM product_skus s JOIN product_prices pr ON pr.sku_id = s.id
                        WHERE s.product_id = p.id AND s.active AND pr.country = :country)
            """;
    private static final String MIN_PRICE = """
            (SELECT min(pr.amount) FROM product_skus s JOIN product_prices pr ON pr.sku_id = s.id
             WHERE s.product_id = p.id AND s.active AND pr.country = :country)
            """;

    public record Search(String country, String category, String material, String origin, String brand,
                         String impactLevel, String q, String sort, int page, int size) {}

    public record Results(List<UUID> ids, long total) {}

    public Results search(Search search) {
        var params = new MapSqlParameterSource("country", search.country());
        var sql = new StringBuilder(BASE);
        if (search.category() != null) {
            sql.append(" AND c.slug = :category");
            params.addValue("category", search.category());
        }
        if (search.material() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM product_materials m WHERE m.product_id = p.id AND m.material_code = :material)");
            params.addValue("material", search.material());
        }
        if (search.origin() != null) {
            sql.append(" AND p.origin_country = :origin");
            params.addValue("origin", search.origin());
        }
        if (search.brand() != null) {
            sql.append(" AND b.slug = :brand");
            params.addValue("brand", search.brand());
        }
        if (search.impactLevel() != null) {
            sql.append(" AND i.level = :level");
            params.addValue("level", search.impactLevel());
        }
        if (search.q() != null) {
            sql.append(" AND (p.name ILIKE :q OR p.slug ILIKE :q OR p.description ILIKE :q)");
            params.addValue("q", "%" + search.q().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
            // PostgreSQL uses the explicitly selected escape character for literal search.
            int start = sql.lastIndexOf(" AND (p.name");
            sql.replace(start, sql.length(),
                    " AND (p.name ILIKE :q ESCAPE '!' OR p.slug ILIKE :q ESCAPE '!' OR p.description ILIKE :q ESCAPE '!')");
        }
        long count = named.queryForObject("SELECT count(*) " + sql, params, Long.class);
        String order = switch (search.sort()) {
            case "price_asc" -> MIN_PRICE + " ASC NULLS LAST";
            case "price_desc" -> MIN_PRICE + " DESC NULLS LAST";
            case "impact_asc" -> "i.footprint_kg_co2e ASC NULLS LAST";
            default -> "lower(p.name) ASC";
        };
        params.addValue("limit", search.size()).addValue("offset", (long) search.page() * search.size());
        var ids = named.query("SELECT p.id " + sql + " ORDER BY " + order + ", p.id LIMIT :limit OFFSET :offset",
                params, (rs, n) -> rs.getObject("id", UUID.class));
        return new Results(ids, count);
    }

    public Optional<UUID> productId(String slug, String country) {
        return named.query("SELECT p.id " + BASE + " AND p.slug = :slug",
                Map.of("country", country, "slug", slug), (rs, n) -> rs.getObject("id", UUID.class))
                .stream().findFirst();
    }

    public Optional<CatalogModels.BrandProfile> brand(String slug) {
        return jdbc.query("""
                SELECT id, slug, name, logo_path, description FROM brands WHERE slug = ? AND status = 'ACTIVE'
                """, (rs, n) -> new CatalogModels.BrandProfile(rs.getObject("id", UUID.class), rs.getString("slug"),
                rs.getString("name"), rs.getString("logo_path"), rs.getString("description")), slug).stream().findFirst();
    }

    public CatalogModels.Filters filters(String country) {
        var params = Map.of("country", country);
        var categories = named.query("SELECT DISTINCT c.id, c.slug, c.name " + BASE + " ORDER BY c.name",
                params, (rs, n) -> new CatalogModels.Category(rs.getObject("id", UUID.class),
                        rs.getString("slug"), rs.getString("name")));
        var brands = named.query("SELECT DISTINCT b.id, b.slug, b.name, b.logo_path " + BASE + " ORDER BY b.name",
                params, (rs, n) -> new CatalogModels.Brand(rs.getObject("id", UUID.class),
                        rs.getString("slug"), rs.getString("name"), rs.getString("logo_path")));
        // La faceta usa los códigos de materiales de productos visibles en el país.
        var materials = named.queryForList("SELECT DISTINCT m.code FROM materials m JOIN product_materials pm "
                + "ON pm.material_code = m.code JOIN products p ON p.id = pm.product_id "
                + "JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE' "
                + "WHERE p.status = 'ACTIVE' AND EXISTS (SELECT 1 FROM product_skus s JOIN product_prices pr "
                + "ON pr.sku_id = s.id WHERE s.product_id = p.id AND s.active AND pr.country = :country) ORDER BY m.code",
                params, String.class);
        var origins = named.queryForList("SELECT DISTINCT p.origin_country " + BASE
                + " AND p.origin_country IS NOT NULL ORDER BY p.origin_country", params, String.class);
        var levels = named.queryForList("SELECT DISTINCT i.level " + BASE
                + " AND i.level IS NOT NULL ORDER BY i.level", params, String.class);
        return new CatalogModels.Filters(categories, materials, origins, brands, levels);
    }

    public List<UUID> exportProductIds(String country) {
        return named.query("SELECT p.id " + BASE + " ORDER BY lower(p.name), p.id",
                Map.of("country", country), (rs, n) -> rs.getObject("id", UUID.class));
    }

    public List<CatalogModels.BrandProfile> exportBrands(String country) {
        return named.query("""
                SELECT b.id, b.slug, b.name, b.logo_path, b.description
                FROM brands b
                WHERE b.status = 'ACTIVE'
                AND EXISTS (SELECT 1 FROM products p
                    WHERE p.brand_id = b.id AND p.status = 'ACTIVE'
                    AND EXISTS (SELECT 1 FROM product_skus s JOIN product_prices pr ON pr.sku_id = s.id
                        WHERE s.product_id = p.id AND s.active AND pr.country = :country))
                ORDER BY b.name, b.id
                """, Map.of("country", country), (rs, n) -> new CatalogModels.BrandProfile(
                rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                rs.getString("logo_path"), rs.getString("description")));
    }

    public List<CatalogModels.LivePrice> prices(List<UUID> ids, String country) {
        return named.query("""
                SELECT s.id, pr.amount, pr.currency, s.stock_on_hand - s.stock_reserved AS available
                FROM product_skus s JOIN products p ON p.id = s.product_id AND p.status = 'ACTIVE'
                JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
                JOIN product_prices pr ON pr.sku_id = s.id AND pr.country = :country
                WHERE s.active AND s.id IN (:ids) ORDER BY s.id
                """, Map.of("country", country, "ids", ids), (rs, n) -> new CatalogModels.LivePrice(
                rs.getObject("id", UUID.class), new CatalogModels.Price(money(rs.getBigDecimal("amount")),
                rs.getString("currency")), rs.getInt("available"), rs.getInt("available") > 0));
    }

    public List<UUID> alternatives(UUID productId, String country) {
        return named.query("""
                SELECT p.id FROM products p
                JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
                JOIN product_impact target ON target.product_id = :id AND target.country = :country
                JOIN products original ON original.id = :id
                JOIN product_impact i ON i.product_id = p.id AND i.country = :country
                WHERE p.status = 'ACTIVE' AND p.id <> :id AND p.category_id = original.category_id
                AND i.footprint_kg_co2e < target.footprint_kg_co2e
                AND EXISTS (SELECT 1 FROM product_skus s JOIN product_prices pr ON pr.sku_id = s.id
                    WHERE s.product_id = p.id AND s.active AND pr.country = :country
                    AND s.stock_on_hand > s.stock_reserved)
                ORDER BY i.footprint_kg_co2e, """ + MIN_PRICE + ", p.id LIMIT 3",
                Map.of("id", productId, "country", country), (rs, n) -> rs.getObject("id", UUID.class));
    }

    public Optional<CatalogModels.Product> product(UUID id, String country) {
        var rows = jdbc.query("""
                SELECT p.id, p.slug, p.name, p.description, p.status, p.origin_country, p.transport_mode,
                       p.no_packaging, p.created_at, p.updated_at, b.id AS brand_id, b.slug AS brand_slug,
                       b.name AS brand_name, b.logo_path, c.id AS category_id, c.slug AS category_slug,
                       c.name AS category_name, i.country, i.footprint_kg_co2e, i.kg_materials,
                       i.kg_packaging, i.kg_transport, i.declared_footprint_kg_co2e, i.quality, i.level, i.baseline_kg_co2e,
                       i.factor_set_version, i.computed_at
                FROM products p JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
                JOIN categories c ON c.id = p.category_id
                LEFT JOIN product_impact i ON i.product_id = p.id AND i.country = ?
                WHERE p.id = ? AND p.status = 'ACTIVE'
                """, (rs, n) -> new ProductRow(
                rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                rs.getString("description"), rs.getString("status"), rs.getString("origin_country"),
                rs.getString("transport_mode"), rs.getBoolean("no_packaging"),
                instant(rs, "created_at"), instant(rs, "updated_at"),
                new CatalogModels.Brand(rs.getObject("brand_id", UUID.class), rs.getString("brand_slug"),
                        rs.getString("brand_name"), rs.getString("logo_path")),
                new CatalogModels.Category(rs.getObject("category_id", UUID.class),
                        rs.getString("category_slug"), rs.getString("category_name")), impact(rs)), country, id);
        if (rows.isEmpty()) return Optional.empty();
        var p = rows.getFirst();
        var images = jdbc.query("""
                SELECT file_path, width, height, alt FROM product_images WHERE product_id = ? ORDER BY position, id
                """, (rs, n) -> new CatalogModels.Image(rs.getString("file_path"), (Integer) rs.getObject("width"),
                (Integer) rs.getObject("height"), rs.getString("alt")), id);
        var materials = jdbc.query("""
                SELECT m.code, m.name_es, pm.mass_kg, pm.is_packaging
                FROM product_materials pm JOIN materials m ON m.code = pm.material_code
                WHERE pm.product_id = ? ORDER BY pm.is_packaging, m.code
                """, (rs, n) -> new CatalogModels.Material(rs.getString("code"), rs.getString("name_es"),
                rs.getBigDecimal("mass_kg").setScale(3).toPlainString(), rs.getBoolean("is_packaging")), id);
        var skus = jdbc.query("""
                SELECT s.id, s.sku_code, s.attributes::text AS attributes, s.stock_on_hand - s.stock_reserved AS available,
                       pr.amount, pr.currency
                FROM product_skus s LEFT JOIN product_prices pr ON pr.sku_id = s.id AND pr.country = ?
                WHERE s.product_id = ? AND s.active ORDER BY s.sku_code
                """, (rs, n) -> {
                    int available = rs.getInt("available");
                    var amount = rs.getBigDecimal("amount");
                    Map<String, Object> attributes = json.readValue(rs.getString("attributes"), new TypeReference<>() {});
                    return new CatalogModels.Sku(rs.getObject("id", UUID.class), rs.getString("sku_code"), attributes,
                            amount == null ? null : new CatalogModels.Price(money(amount), rs.getString("currency")),
                            available > 0 && amount != null, available);
                }, country, id);
        var certifications = jdbc.query("""
                SELECT c.type, c.issuer, c.valid_until FROM certifications c
                JOIN product_certifications pc ON pc.certification_id = c.id
                JOIN products p ON p.id = pc.product_id AND p.brand_id = c.brand_id
                WHERE pc.product_id = ? AND c.status = 'VERIFIED'
                AND (c.valid_until IS NULL OR c.valid_until >= CURRENT_DATE)
                ORDER BY c.type, c.id
                """, (rs, n) -> new CatalogModels.Certification(rs.getString("type"), rs.getString("issuer"),
                rs.getDate("valid_until") == null ? null : rs.getDate("valid_until").toLocalDate().toString()), id);
        return Optional.of(new CatalogModels.Product(p.id(), p.slug(), p.name(), p.description(), p.status(),
                p.brand(), p.category(), images, skus, materials, p.origin(), p.mode(), p.noPackaging(),
                p.impact(), certifications, p.createdAt(), p.updatedAt()));
    }

    private record ProductRow(UUID id, String slug, String name, String description, String status,
                              String origin, String mode, boolean noPackaging, java.time.Instant createdAt,
                              java.time.Instant updatedAt, CatalogModels.Brand brand,
                              CatalogModels.Category category, CatalogModels.Impact impact) {}

    private static CatalogModels.Impact impact(ResultSet rs) throws SQLException {
        BigDecimal footprint = rs.getBigDecimal("footprint_kg_co2e");
        if (footprint == null) return null;
        BigDecimal baseline = rs.getBigDecimal("baseline_kg_co2e");
        return new CatalogModels.Impact(rs.getString("country"), display(footprint),
                new CatalogModels.Breakdown(display(rs.getBigDecimal("kg_materials")),
                        display(rs.getBigDecimal("kg_packaging")), display(rs.getBigDecimal("kg_transport"))),
                rs.getString("quality"), rs.getString("level"), display(baseline),
                baseline == null ? null : display(baseline.subtract(footprint)),
                rs.getString("factor_set_version"), instant(rs, "computed_at").toString(),
                display(rs.getBigDecimal("declared_footprint_kg_co2e")));
    }

    private static java.time.Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static String display(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
