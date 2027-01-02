package app.ecoshop.backend.brand;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUser;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Resuelve el ámbito de marca y autoriza las operaciones de catálogo (ARCHITECTURE §13.2).
 * El identificador de marca nunca se acepta del cliente: se resuelve por la pertenencia
 * del llamador, salvo que sea PLATFORM_ADMIN, que puede operar sobre cualquier marca.
 */
@Component
public class BrandAccess {

    private final CurrentUserProvider identity;
    private final UserRepository users;
    private final JdbcTemplate db;

    public BrandAccess(CurrentUserProvider identity, UserRepository users, JdbcTemplate db) {
        this.identity = identity;
        this.users = users;
        this.db = db;
    }

    /** Perfil local del llamador; sin perfil local la operación se deniega. */
    public User user(CurrentUser current) {
        return users.findByAuthSubject(current.subject()).orElseThrow(BrandAccess::denied);
    }

    /** Exige un PLATFORM_ADMIN para las operaciones de plataforma. */
    public User admin(User user) {
        if (!user.platformAdmin()) throw denied();
        return user;
    }

    /** Marca única del BRAND_ADMIN: un miembro de marca con una sola marca. */
    public UUID ownBrand(User user) {
        List<UUID> brands = db.queryForList("""
                select brand_id from brand_members where user_id = ? and role in ('OWNER', 'MANAGER')
                order by brand_id
                """, UUID.class, user.id());
        if (brands.size() != 1) throw denied();
        return brands.getFirst();
    }

    /** Autoriza al miembro de la marca o al PLATFORM_ADMIN y devuelve la marca del producto. */
    public UUID productBrand(User user, UUID productId) {
        List<UUID> brands = db.query("""
                select p.brand_id from products p where p.id = ?
                and (exists (select 1 from users u where u.id = ? and u.is_platform_admin)
                  or exists (select 1 from brand_members m where m.user_id = ? and m.brand_id = p.brand_id))
                """, (rs, n) -> rs.getObject(1, UUID.class), productId, user.id(), user.id());
        if (brands.isEmpty()) throw productNotFound();
        return brands.getFirst();
    }

    /** Autoriza al miembro de la marca o al PLATFORM_ADMIN y devuelve la marca del SKU. */
    public UUID skuBrand(User user, UUID skuId) {
        List<UUID> brands = db.query("""
                select p.brand_id from product_skus s join products p on p.id = s.product_id where s.id = ?
                and (exists (select 1 from users u where u.id = ? and u.is_platform_admin)
                  or exists (select 1 from brand_members m where m.user_id = ? and m.brand_id = p.brand_id))
                """, (rs, n) -> rs.getObject(1, UUID.class), skuId, user.id(), user.id());
        if (brands.isEmpty()) throw skuNotFound();
        return brands.getFirst();
    }

    public static ApiException denied() {
        return new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied.");
    }

    public static ApiException productNotFound() {
        return new ApiException(ErrorCode.PRODUCT_NOT_FOUND, HttpStatus.NOT_FOUND, "Product not found.");
    }

    public static ApiException brandNotFound() {
        return new ApiException(ErrorCode.BRAND_NOT_FOUND, HttpStatus.NOT_FOUND, "Brand not found.");
    }

    public static ApiException skuNotFound() {
        return new ApiException(ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "SKU not found.");
    }

    public static ApiException invalid(String message) {
        return new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST, message);
    }

    public static ApiException slugExists() {
        return new ApiException(ErrorCode.SLUG_ALREADY_EXISTS, HttpStatus.CONFLICT, "Slug already exists.");
    }

    public static ApiException skuCodeExists() {
        return new ApiException(ErrorCode.SKU_CODE_ALREADY_EXISTS, HttpStatus.CONFLICT, "SKU code already exists.");
    }

    public static ApiException invalidProductState(String message) {
        return new ApiException(ErrorCode.INVALID_PRODUCT_STATE, HttpStatus.CONFLICT, message);
    }

    public static ApiException invalidBrandState(String message) {
        return new ApiException(ErrorCode.INVALID_BRAND_STATE, HttpStatus.CONFLICT, message);
    }

    public static ApiException invitationEmailMismatch() {
        return new ApiException(ErrorCode.INVITATION_EMAIL_MISMATCH, HttpStatus.FORBIDDEN,
                "The invitation does not belong to this account.");
    }

    public static ApiException invitationNotFound() {
        return new ApiException(ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "Invitation not found.");
    }
}
