package app.ecoshop.backend.agent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Búsqueda del contexto que el Backend entrega al IA Core (ARCHITECTURE §4.2 paso 4, §9.8).
 * Solo devuelve hechos públicos de la tienda: entradas de FAQ publicadas y, si el chat viene de una
 * ficha, el impacto del producto y hasta tres alternativas de menor huella. La misma consulta de
 * alternativas alimenta la ficha pública.
 */
@Repository
public class AgentContextRepository {

    private static final int FAQ_LIMIT = 4;
    private static final int ALTERNATIVES_LIMIT = 3;

    private final NamedParameterJdbcTemplate jdbc;

    public AgentContextRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /** Entradas de FAQ publicadas más relevantes para el mensaje, hasta un máximo de cuatro. */
    public List<AiContextBlock> faq(String query, String country) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        var params = new MapSqlParameterSource("query", query).addValue("country", country)
                .addValue("limit", FAQ_LIMIT);
        return jdbc.query("""
                SELECT id, question, answer
                FROM faq_entries
                WHERE published
                AND (country_scope IS NULL OR country_scope = :country)
                AND search_vector @@ websearch_to_tsquery('spanish', :query)
                ORDER BY ts_rank(search_vector, websearch_to_tsquery('spanish', :query)) DESC, id
                LIMIT :limit
                """, params, (rs, row) -> new AiContextBlock(
                "faq_" + rs.getObject("id", UUID.class), ContextBlockType.FAQ,
                rs.getString("question"), rs.getString("answer"), null));
    }

    /** Bloque con el impacto ambiental del producto abierto en la ficha, si tiene impacto calculado. */
    public Optional<AiContextBlock> productImpact(UUID productId, String country) {
        var params = new MapSqlParameterSource("id", productId).addValue("country", country);
        List<AiContextBlock> blocks = jdbc.query("""
                SELECT p.id, p.name, i.footprint_kg_co2e, i.quality, i.level, i.baseline_kg_co2e
                FROM products p
                JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
                LEFT JOIN product_impact i ON i.product_id = p.id AND i.country = :country
                WHERE p.id = :id AND p.status = 'ACTIVE'
                """, params, (rs, row) -> {
            BigDecimal footprint = rs.getBigDecimal("footprint_kg_co2e");
            if (footprint == null) {
                return null;
            }
            String quality = rs.getString("quality");
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("footprint_kg_co2e", display(footprint));
            data.put("quality", quality);
            data.put("level", rs.getString("level"));
            data.put("category_baseline_kg_co2e", display(rs.getBigDecimal("baseline_kg_co2e")));
            return new AiContextBlock("prd_" + rs.getObject("id", UUID.class),
                    ContextBlockType.PRODUCT_IMPACT, rs.getString("name"),
                    "Huella " + qualityLabel(quality) + " de " + display(footprint)
                            + " kg CO2e por unidad en " + country + ".",
                    data);
        });
        return blocks.stream().filter(Objects::nonNull).findFirst();
    }

    /** Alternativas de menor huella de la misma categoría con stock en el país, hasta tres. */
    public List<AiContextBlock> alternatives(UUID productId, String country) {
        var params = new MapSqlParameterSource("id", productId).addValue("country", country)
                .addValue("limit", ALTERNATIVES_LIMIT);
        return jdbc.query("""
                SELECT p.id, p.name, i.footprint_kg_co2e, i.quality, i.level
                FROM products p
                JOIN brands b ON b.id = p.brand_id AND b.status = 'ACTIVE'
                JOIN product_impact target ON target.product_id = :id AND target.country = :country
                JOIN products original ON original.id = :id
                JOIN product_impact i ON i.product_id = p.id AND i.country = :country
                WHERE p.status = 'ACTIVE' AND p.id <> :id AND p.category_id = original.category_id
                AND i.footprint_kg_co2e < target.footprint_kg_co2e
                AND EXISTS (SELECT 1 FROM product_skus s JOIN product_prices pr ON pr.sku_id = s.id
                    WHERE s.product_id = p.id AND s.active AND pr.country = :country
                    AND s.stock_on_hand > s.stock_reserved)
                ORDER BY i.footprint_kg_co2e, p.id
                LIMIT :limit
                """, params, (rs, row) -> {
            BigDecimal footprint = rs.getBigDecimal("footprint_kg_co2e");
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("footprint_kg_co2e", display(footprint));
            data.put("quality", rs.getString("quality"));
            data.put("level", rs.getString("level"));
            return new AiContextBlock("alt_" + rs.getObject("id", UUID.class),
                    ContextBlockType.ALTERNATIVES, rs.getString("name"),
                    "Alternativa de menor huella: " + rs.getString("name") + ", "
                            + display(footprint) + " kg CO2e por unidad en " + country + ".",
                    data);
        });
    }

    /**
     * Describe el origen de la cifra según su {@code quality} (ARCHITECTURE §9.6): una huella no
     * puede presentarse como estimada si fue declarada por la marca o verificada por una medición.
     */
    private static String qualityLabel(String quality) {
        if (quality == null) {
            return "estimada";
        }
        return switch (quality) {
            case "DECLARED" -> "declarada por la marca";
            case "VERIFIED" -> "verificada";
            default -> "estimada";
        };
    }

    private static String display(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
