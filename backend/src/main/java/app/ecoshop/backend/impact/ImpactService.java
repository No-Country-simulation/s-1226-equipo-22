package app.ecoshop.backend.impact;

import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

/** Sole writer of product_impact. Calculations use the active version and never update order snapshots. */
@Service
public class ImpactService {
    private static final String METHOD = "ARCHITECTURE.md#92-fórmula-por-unidad-y-por-país-de-destino-c";
    private final JdbcTemplate db;
    private final DemoProperties demo;

    public ImpactService(JdbcTemplate db, DemoProperties demo) {
        this.db = db;
        this.demo = demo;
    }

    private record Product(UUID category, String origin, String mode, boolean noPackaging, BigDecimal declared) {}
    private record Material(String code, BigDecimal mass, boolean packaging) {}
    private record Factor(String code, String unit, BigDecimal value, String source, int year) {
        ImpactResult.FactorSource reference() {
            return new ImpactResult.FactorSource(code, unit, value, source, year);
        }
    }

    @Transactional(readOnly = true)
    public ImpactResult preview(UUID productId, String country) {
        return calculate(productId, country, activeVersion());
    }

    @Transactional
    public ImpactResult publish(UUID productId, String country) {
        String version = lockActiveVersion();
        lockProduct(productId);
        String signature = inputSignature(productId, country, version);
        ImpactResult result = calculate(productId, country, version);
        persist(result, signature);
        return result;
    }

    /** Refresh only when the inputs used by the calculation have changed. */
    @Transactional
    public void publishIfChanged(UUID productId, String country) {
        String version = lockActiveVersion();
        lockProduct(productId);
        String signature = inputSignature(productId, country, version);
        Boolean current = db.queryForObject("""
                select exists (select 1 from product_impact
                where product_id = ? and country = ? and input_signature = ?)
                """, Boolean.class, productId, country, signature);
        if (!Boolean.TRUE.equals(current)) persist(calculate(productId, country, version), signature);
    }

    /** Remove a product's calculated results inside the caller's product-deletion transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteForProduct(UUID productId) {
        db.update("delete from product_impact where product_id = ?", productId);
    }

    @Transactional
    public int activateAndRecalculate(String version) {
        // Serialize activation with other activations before changing the unique active set.
        List<String> versions = db.query("select version from emission_factor_sets order by version for update",
                (rs, row) -> rs.getString(1));
        if (!versions.contains(version)) throw missing("Factor set not found.");
        db.update("update emission_factor_sets set status = 'RETIRED' where status = 'ACTIVE' and version <> ?", version);
        db.update("update emission_factor_sets set status = 'ACTIVE', published_at = coalesce(published_at, now()) where version = ?", version);
        return recalculate(version);
    }

    @Transactional
    public int recalculate() {
        return recalculate(lockActiveVersion());
    }

    /** Acquire before locking product rows in a surrounding publication transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String lockActiveVersion() {
        // Lock all sets in the same order as activation. Reading the status after
        // acquiring the locks also handles an activation that committed while waiting.
        record SetState(String version, String status) {}
        List<SetState> sets = db.query("select version, status from emission_factor_sets order by version for share",
                (rs, row) -> new SetState(rs.getString(1), rs.getString(2)));
        List<String> active = sets.stream().filter(s -> s.status.equals("ACTIVE")).map(SetState::version).toList();
        if (active.size() != 1) throw incomplete("An active factor set is required.");
        return active.getFirst();
    }

    private int recalculate(String version) {
        List<UUID> products = db.query("select id from products where status = 'ACTIVE' or id in (select product_id from product_impact) order by id",
                (rs, row) -> rs.getObject(1, UUID.class));
        int count = 0;
        for (UUID id : products) {
            lockProduct(id);
            String signature = inputSignature(id, demo.country(), version);
            ImpactResult result = calculate(id, demo.country(), version);
            persist(result, signature);
            count++;
        }
        return count;
    }

    private void lockProduct(UUID id) {
        List<UUID> products = db.query("select id from products where id = ? for update",
                (rs, row) -> rs.getObject(1, UUID.class), id);
        if (products.isEmpty()) throw missing("Product not found.");
    }

    private String inputSignature(UUID id, String country, String version) {
        List<String> signatures = db.query("""
                select md5(jsonb_build_object(
                    'category', p.category_id, 'brand', p.brand_id, 'origin', p.origin_country,
                    'mode', p.transport_mode, 'no_packaging', p.no_packaging,
                    'declared', p.declared_footprint_kg_co2e, 'country', ?, 'version', ?,
                    'materials', (select jsonb_agg(jsonb_build_array(material_code, mass_kg, is_packaging)
                         order by material_code, mass_kg, is_packaging)
                         from product_materials where product_id = p.id),
                    'factors', (select jsonb_agg(jsonb_build_array(code, kind, unit, value, source_name, source_year)
                         order by code, kind) from emission_factors where set_version = ?),
                    'distance', (select jsonb_agg(distance_km order by distance_km) from country_distances
                         where origin_country = p.origin_country and destination_country = ? and mode = p.transport_mode),
                    'baseline', (select kg_co2e_per_unit from category_baselines
                         where category_id = p.category_id and factor_set_version = ?),
                    'thresholds', (select jsonb_object_agg(key, value) from impact_config
                         where key in ('LOW_MAX_RATIO', 'MEDIUM_MAX_RATIO')),
                    'certifications', (select jsonb_agg(c.type order by c.type) from certifications c
                         join product_certifications pc on pc.certification_id = c.id
                         where pc.product_id = p.id and c.brand_id = p.brand_id and c.status = 'VERIFIED'
                         and (c.valid_until is null or c.valid_until >= current_date))
                )::text) from products p where p.id = ?
                """, (rs, row) -> rs.getString(1), country, version, version, country, version, id);
        if (signatures.isEmpty()) throw missing("Product not found.");
        return signatures.getFirst();
    }

    private String activeVersion() {
        List<String> versions = db.query("select version from emission_factor_sets where status = 'ACTIVE'",
                (rs, row) -> rs.getString(1));
        if (versions.size() != 1) throw incomplete("An active factor set is required.");
        return versions.getFirst();
    }

    private ImpactResult calculate(UUID id, String country, String version) {
        if (country == null || !country.equals(demo.country()))
            throw new ApiException(ErrorCode.COUNTRY_NOT_ENABLED, HttpStatus.UNPROCESSABLE_ENTITY, "Country is not enabled.");
        List<Product> products = db.query("""
                select category_id, origin_country, transport_mode, no_packaging, declared_footprint_kg_co2e
                from products where id = ?
                """, (rs, row) -> new Product(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getBoolean(4), rs.getBigDecimal(5)), id);
        if (products.isEmpty()) throw missing("Product not found.");
        Product product = products.getFirst();
        if (product.origin == null || !product.origin.matches("[A-Z]{2}") || product.mode == null)
            throw incomplete("Origin and transport mode are required.");
        if (product.declared != null && product.declared.signum() <= 0)
            throw incomplete("Declared footprint must be positive.");

        List<Material> materials = db.query("""
                select material_code, mass_kg, is_packaging from product_materials
                where product_id = ? order by material_code, id
                """, (rs, row) -> new Material(rs.getString(1), rs.getBigDecimal(2), rs.getBoolean(3)), id);
        if (materials.stream().noneMatch(m -> !m.packaging)
                || (!product.noPackaging && materials.stream().noneMatch(m -> m.packaging))
                || (product.noPackaging && materials.stream().anyMatch(m -> m.packaging)))
            throw incomplete("Complete material and packaging masses are required.");
        BigDecimal materialKg = BigDecimal.ZERO;
        BigDecimal packagingKg = BigDecimal.ZERO;
        BigDecimal mass = BigDecimal.ZERO;
        List<ImpactResult.FactorSource> sources = new ArrayList<>();
        for (Material material : materials) {
            if (material.mass.signum() <= 0 || material.mass.scale() > 3)
                throw incomplete("Material mass must be positive with at most three decimals.");
            mass = mass.add(material.mass);
            if (product.declared == null) {
                Factor factor = factor(version, material.code, "MATERIAL", "kg CO2e/kg");
                addSource(sources, factor);
                BigDecimal emission = material.mass.multiply(factor.value);
                if (material.packaging) packagingKg = packagingKg.add(emission);
                else materialKg = materialKg.add(emission);
            }
        }
        List<BigDecimal> distances = db.query("""
                select distance_km from country_distances
                where origin_country = ? and destination_country = ? and mode = ?
                """, (rs, row) -> rs.getBigDecimal(1), product.origin, country, product.mode);
        if (distances.size() != 1) throw incomplete("Transport distance is unavailable.");
        Factor transport = factor(version, product.mode, "TRANSPORT", "kg CO2e/t-km");
        addSource(sources, transport);
        BigDecimal transportKg = mass.movePointLeft(3).multiply(distances.getFirst()).multiply(transport.value);
        BigDecimal subtotal = product.declared != null ? product.declared : materialKg.add(packagingKg);
        BigDecimal total = round(subtotal.add(transportKg));
        if (total.signum() <= 0) throw incomplete("Calculated footprint must be positive.");
        List<BigDecimal> baselines = db.query("""
                select kg_co2e_per_unit from category_baselines where category_id = ? and factor_set_version = ?
                """, (rs, row) -> rs.getBigDecimal(1), product.category, version);
        BigDecimal baseline = baselines.isEmpty() ? null : baselines.getFirst();
        String quality = product.declared == null ? "ESTIMATED" : "DECLARED";
        List<String> certifications = db.query("""
                select c.type from certifications c join product_certifications pc on pc.certification_id = c.id
                join products p on p.id = pc.product_id and p.brand_id = c.brand_id
                where pc.product_id = ? and c.status = 'VERIFIED'
                and (c.valid_until is null or c.valid_until >= current_date)
                """, (rs, row) -> rs.getString(1), id);
        if (product.declared != null && certifications.contains("LCA_REPORT")) quality = "VERIFIED";
        String level = "UNRATED";
        if (certifications.contains("CARBON_NEUTRAL")) level = "NEUTRAL";
        else if (baseline != null) {
            BigDecimal low = threshold("LOW_MAX_RATIO");
            BigDecimal medium = threshold("MEDIUM_MAX_RATIO");
            if (low.compareTo(medium) > 0) throw incomplete("Impact thresholds are invalid.");
            level = total.compareTo(baseline.multiply(low)) <= 0 ? "LOW_IMPACT"
                    : total.compareTo(baseline.multiply(medium)) <= 0 ? "MEDIUM_IMPACT" : "HIGH_IMPACT";
        }
        return new ImpactResult(id, country, total, product.declared == null ? round(materialKg) : null,
                product.declared == null ? round(packagingKg) : null, round(transportKg), product.declared,
                quality, level, baseline, version, Instant.now(), METHOD, List.copyOf(sources));
    }

    private Factor factor(String version, String code, String kind, String unit) {
        List<Factor> factors = db.query("""
                select code, unit, value, source_name, source_year from emission_factors
                where set_version = ? and code = ? and kind = ?
                """, (rs, row) -> new Factor(rs.getString(1), rs.getString(2), rs.getBigDecimal(3),
                rs.getString(4), rs.getInt(5)), version, code, kind);
        if (factors.size() != 1) throw incomplete("Emission factor is unavailable: " + code);
        Factor f = factors.getFirst();
        if (!unit.equals(f.unit) || f.value.signum() < 0 || f.source == null || f.source.isBlank() || f.year <= 0)
            throw incomplete("Emission factor metadata is invalid: " + code);
        return f;
    }

    private BigDecimal threshold(String key) {
        List<String> values = db.query("select value from impact_config where key = ?", (rs, row) -> rs.getString(1), key);
        try {
            BigDecimal value = new BigDecimal(values.getFirst());
            if (value.signum() <= 0) throw incomplete("Impact threshold is invalid.");
            return value;
        } catch (NumberFormatException | java.util.NoSuchElementException ex) {
            throw incomplete("Impact threshold is unavailable or invalid.");
        }
    }

    private static void addSource(List<ImpactResult.FactorSource> sources, Factor factor) {
        if (!sources.contains(factor.reference())) sources.add(factor.reference());
    }

    private void persist(ImpactResult r, String signature) {
        db.update("""
                insert into product_impact (id, product_id, country, footprint_kg_co2e, kg_materials,
                kg_packaging, kg_transport, declared_footprint_kg_co2e, quality, level, baseline_kg_co2e, factor_set_version, computed_at, input_signature)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (product_id, country) do update set
                footprint_kg_co2e = excluded.footprint_kg_co2e, kg_materials = excluded.kg_materials,
                kg_packaging = excluded.kg_packaging, kg_transport = excluded.kg_transport,
                declared_footprint_kg_co2e = excluded.declared_footprint_kg_co2e,
                input_signature = excluded.input_signature,
                quality = excluded.quality, level = excluded.level, baseline_kg_co2e = excluded.baseline_kg_co2e,
                factor_set_version = excluded.factor_set_version, computed_at = excluded.computed_at
                """, UuidV7.generate(), r.productId(), r.country(), r.footprintKgCo2e(), r.kgMaterials(),
                r.kgPackaging(), r.kgTransport(), r.declaredFootprintKgCo2e(), r.quality(), r.level(), r.baselineKgCo2e(),
                r.factorSetVersion(), java.sql.Timestamp.from(r.computedAt()), signature);
    }

    private static BigDecimal round(BigDecimal value) { return value.setScale(3, RoundingMode.HALF_UP); }
    private static ApiException incomplete(String message) {
        return new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
    private static ApiException missing(String message) {
        return new ApiException(ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, message);
    }
}
