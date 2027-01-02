package app.ecoshop.backend.brand;

import app.ecoshop.backend.brand.BrandModels.RateInput;
import app.ecoshop.backend.brand.BrandModels.ShippingRateView;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tarifas de envío de la marca por país (ARCHITECTURE §3.3, §7.1). Una marca requiere tarifa
 * para el país habilitado antes de publicar sus productos.
 */
@Service
public class BrandShippingRateService {

    private final JdbcTemplate db;
    private final BrandAccess access;
    private final DemoProperties demo;

    public BrandShippingRateService(JdbcTemplate db, BrandAccess access, DemoProperties demo) {
        this.db = db;
        this.access = access;
        this.demo = demo;
    }

    @Transactional(readOnly = true)
    public List<ShippingRateView> list(CurrentUser current) {
        UUID brandId = access.ownBrand(access.user(current));
        return load(brandId);
    }

    @Transactional
    public List<ShippingRateView> replace(CurrentUser current, List<RateInput> rates) {
        UUID brandId = access.ownBrand(access.user(current));
        List<RateInput> valid = validate(rates);
        // Same order as publication: brand before any product-row access. Publication takes the
        // factor lock first, then this brand row, so it waits and rechecks rates after this commit.
        List<UUID> brands = db.query("select id from brands where id = ? for update",
                (rs, n) -> rs.getObject("id", UUID.class), brandId);
        if (brands.isEmpty()) throw BrandAccess.brandNotFound();

        boolean keepsDemoCountry = valid.stream().anyMatch(rate -> rate.country().equalsIgnoreCase(demo.country()));
        if (!keepsDemoCountry) {
            List<UUID> activeProducts = db.query("""
                    select id from products where brand_id = ? and status = 'ACTIVE' order by id
                    """, (rs, n) -> rs.getObject("id", UUID.class), brandId);
            if (!activeProducts.isEmpty())
                throw new ApiException(ErrorCode.PRODUCT_VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                        "No se puede quitar la tarifa del país habilitado mientras haya productos activos.",
                        List.of(Map.of("field", "shipping_rates", "country", demo.country(),
                                "product_ids", activeProducts.stream().map(UUID::toString).toList())));
        }

        db.update("delete from shipping_rates where brand_id = ?", brandId);
        for (RateInput rate : valid) {
            db.update("""
                    insert into shipping_rates (id, brand_id, country, amount, free_over) values (?, ?, ?, ?, ?)
                    """, UuidV7.generate(), brandId, rate.country().trim().toUpperCase(), rate.amount(),
                    rate.freeOver());
        }
        return load(brandId);
    }

    private List<RateInput> validate(List<RateInput> rates) {
        List<RateInput> result = new ArrayList<>();
        Set<String> countries = new LinkedHashSet<>();
        for (RateInput rate : rates == null ? List.<RateInput>of() : rates) {
            if (rate == null || blank(rate.country()) || rate.amount() == null)
                throw BrandAccess.invalid("Cada tarifa requiere country y amount.");
            if (!rate.country().trim().matches("[A-Za-z]{2}"))
                throw BrandAccess.invalid("country debe ser un código ISO 3166-1 alfa-2.");
            if (rate.amount().signum() < 0) throw BrandAccess.invalid("amount no puede ser negativo.");
            if (rate.freeOver() != null && rate.freeOver().signum() < 0)
                throw BrandAccess.invalid("free_over no puede ser negativo.");
            String country = rate.country().trim().toUpperCase();
            if (!countries.add(country)) throw BrandAccess.invalid("País duplicado en las tarifas: " + country);
            result.add(new RateInput(country, rate.amount(), rate.freeOver()));
        }
        return result;
    }

    private List<ShippingRateView> load(UUID brandId) {
        return db.query("""
                select id, country, amount, free_over from shipping_rates where brand_id = ? order by country
                """, (rs, n) -> new ShippingRateView(rs.getObject("id", UUID.class), rs.getString("country"),
                money(rs.getBigDecimal("amount")), money(rs.getBigDecimal("free_over"))), brandId);
    }

    private static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
