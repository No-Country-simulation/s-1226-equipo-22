package app.ecoshop.backend.brand;

import app.ecoshop.backend.brand.BrandModels.RateInput;
import app.ecoshop.backend.brand.BrandModels.ShippingRateView;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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

    public BrandShippingRateService(JdbcTemplate db, BrandAccess access) {
        this.db = db;
        this.access = access;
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
