package app.ecoshop.backend.impact;

import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.security.CurrentUserProvider;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
public class ImpactReportController {
    private final JdbcTemplate db;
    private final UserService users;
    private final CurrentUserProvider current;

    public ImpactReportController(JdbcTemplate db, UserService users, CurrentUserProvider current) {
        this.db = db;
        this.users = users;
        this.current = current;
    }

    public record Month(String month, @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal footprint,
                        @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal avoided, long orders) {}
    public record UserReport(@JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal totalFootprintKgCo2e,
                             @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal totalAvoidedVsBaselineKgCo2e,
                             long orders, List<Month> monthly) {}
    public record Level(String level, long units) {}
    public record BrandReport(BigDecimal sales, long units,
                              @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal averageFootprintKgCo2e, List<Level> levels) {}

    @GetMapping("/api/v1/me/impact")
    public UserReport me() {
        var user = users.getProfile(current.requireCurrentUser()).id();
        return reportFor(user);
    }

    UserReport reportFor(java.util.UUID user) {
        List<Month> months = db.query("""
                select to_char(created_at at time zone 'UTC', 'YYYY-MM'),
                case when count(impact_footprint_kg_co2e) = count(*) then sum(impact_footprint_kg_co2e) end,
                case when count(impact_avoided_kg_co2e) = count(*) then sum(impact_avoided_kg_co2e) end,
                count(*)
                from orders where user_id = ? and status = 'PAID' group by 1 order by 1
                """, (rs, row) -> new Month(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getLong(4)), user);
        BigDecimal footprint = months.isEmpty() ? BigDecimal.ZERO : completeSum(months.stream().map(Month::footprint).toList());
        BigDecimal avoided = completeSum(months.stream().map(Month::avoided).toList());
        return new UserReport(footprint, avoided, months.stream().mapToLong(Month::orders).sum(), months);
    }

    @GetMapping("/api/v1/brand/metrics")
    public BrandReport brand(@RequestParam("brand_id") java.util.UUID brandId) {
        var user = users.getProfile(current.requireCurrentUser()).id();
        Integer member = db.queryForObject("select count(*) from brand_members where user_id = ? and brand_id = ?",
                Integer.class, user, brandId);
        if (member == null || member == 0) throw new app.ecoshop.backend.error.ApiException(
                app.ecoshop.backend.error.ErrorCode.FORBIDDEN, org.springframework.http.HttpStatus.FORBIDDEN, "Brand membership required.");
        String from = " from order_items i join orders o on o.id = i.order_id where i.brand_id = ? and o.status = 'PAID' ";
        BrandReport totals = db.queryForObject("""
                select coalesce(sum(i.line_total), 0), coalesce(sum(i.quantity), 0),
                sum(i.footprint_kg_co2e_unit * i.quantity) / nullif(sum(i.quantity) filter
                (where i.footprint_kg_co2e_unit is not null), 0)
                """ + from, (rs, row) -> new BrandReport(rs.getBigDecimal(1), rs.getLong(2), rs.getBigDecimal(3), List.of()), brandId);
        List<Level> levels = db.query("select i.impact_level, sum(i.quantity)" + from
                + " and i.impact_level is not null group by i.impact_level order by i.impact_level",
                (rs, row) -> new Level(rs.getString(1), rs.getLong(2)), brandId);
        return new BrandReport(totals.sales(), totals.units(), totals.averageFootprintKgCo2e(), levels);
    }

    private static BigDecimal completeSum(List<BigDecimal> values) {
        if (values.isEmpty() || values.stream().anyMatch(java.util.Objects::isNull)) return null;
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
