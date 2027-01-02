package app.ecoshop.backend.impact;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
public class ImpactController {
    private final ImpactService impact;
    private final CurrentUserProvider current;
    private final UserService users;
    private final JdbcTemplate db;

    public ImpactController(ImpactService impact, CurrentUserProvider current, UserService users, JdbcTemplate db) {
        this.impact = impact;
        this.current = current;
        this.users = users;
        this.db = db;
    }

    @GetMapping("/api/v1/brand/products/{id}/impact-preview")
    public ImpactResult preview(@PathVariable UUID id, @RequestParam String country) {
        requireBrandProduct(id);
        return impact.preview(id, country);
    }

    @PostMapping("/api/v1/brand/products/{id}/impact")
    public ImpactResult publish(@PathVariable UUID id, @RequestParam String country) {
        requireBrandProduct(id);
        return impact.publish(id, country);
    }

    @PostMapping("/api/v1/admin/emission-factor-sets/{version}/activate")
    public Recalculation activate(@PathVariable String version) {
        requirePlatformAdmin();
        return new Recalculation(impact.activateAndRecalculate(version));
    }

    @PostMapping("/api/v1/admin/impact/recalculate")
    public Recalculation recalculate() {
        requirePlatformAdmin();
        return new Recalculation(impact.recalculate());
    }

    public record Recalculation(int products) {}

    /** El PLATFORM_ADMIN gestiona los productos de cualquier marca (ARCHITECTURE §13.2). */
    private void requireBrandProduct(UUID product) {
        User user = users.getProfile(current.requireCurrentUser());
        Integer count = db.queryForObject("""
                select count(*) from products p
                where p.id = ? and (? or exists (
                select 1 from brand_members m where m.brand_id = p.brand_id and m.user_id = ?))
                """, Integer.class, product, user.platformAdmin(), user.id());
        if (count == null || count == 0) throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND,
                HttpStatus.NOT_FOUND, "Product not found.");
    }

    private void requirePlatformAdmin() {
        if (!users.getProfile(current.requireCurrentUser()).platformAdmin())
            throw new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Platform admin required.");
    }
}
