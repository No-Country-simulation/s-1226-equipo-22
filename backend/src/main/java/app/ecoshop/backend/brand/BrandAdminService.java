package app.ecoshop.backend.brand;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.brand.BrandModels.BrandCreate;
import app.ecoshop.backend.brand.BrandModels.BrandCreated;
import app.ecoshop.backend.brand.BrandModels.BrandUpdate;
import app.ecoshop.backend.brand.BrandModels.BrandView;
import app.ecoshop.backend.brand.BrandModels.ProductCreate;
import app.ecoshop.backend.brand.BrandModels.ProductView;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.security.CurrentUser;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gestión administrativa de marcas y productos por la plataforma (ARCHITECTURE §3.4, §13.2).
 * La plataforma aprueba empresas registradas y opera sobre cualquier marca; los productos se
 * delegan en {@link BrandProductService}, que ya autoriza al PLATFORM_ADMIN.
 */
@Service
public class BrandAdminService {

    private static final Set<String> STATUSES =
            Set.of("PENDING_APPROVAL", "ACTIVE", "REJECTED", "SUSPENDED");
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "PENDING_APPROVAL", Set.of("ACTIVE", "REJECTED"),
            "ACTIVE", Set.of("SUSPENDED"),
            "REJECTED", Set.of("ACTIVE"),
            "SUSPENDED", Set.of("ACTIVE"));

    private final JdbcTemplate db;
    private final BrandAccess access;
    private final BrandProfileService profiles;
    private final BrandMemberService members;
    private final BrandProductService products;
    private final AuditService audit;

    public BrandAdminService(JdbcTemplate db, BrandAccess access, BrandProfileService profiles,
            BrandMemberService members, BrandProductService products, AuditService audit) {
        this.db = db;
        this.access = access;
        this.profiles = profiles;
        this.members = members;
        this.products = products;
        this.audit = audit;
    }

    @Transactional
    public BrandCreated create(BrandCreate request, CurrentUser current) {
        User admin = access.admin(access.user(current));
        if (request == null) throw BrandAccess.invalid("La solicitud es obligatoria.");
        if (request.ownerEmail() == null || request.ownerEmail().isBlank())
            throw BrandAccess.invalid("El correo del propietario es obligatorio al crear una marca desde plataforma.");
        BrandView brand = profiles.create(request.name(), request.slug(), request.description(),
                request.logoFileId(), request.logoPath(), "ACTIVE");
        BrandModels.InvitationView invitation = members.issue(brand.id(), request.ownerEmail(), "OWNER");
        audit.record(admin.id(), "BRAND_CREATED", "BRAND", brand.id(), Map.of("slug", brand.slug()));
        return new BrandCreated(brand, invitation);
    }

    @Transactional(readOnly = true)
    public List<BrandView> list(CurrentUser current, String status) {
        access.admin(access.user(current));
        if (status != null && !status.isBlank() && !STATUSES.contains(status.toUpperCase()))
            throw BrandAccess.invalid("El estado de marca no es válido.");
        return profiles.list(status);
    }

    @Transactional(readOnly = true)
    public BrandView get(CurrentUser current, UUID brandId) {
        access.admin(access.user(current));
        return profiles.load(brandId);
    }

    @Transactional
    public BrandView update(CurrentUser current, UUID brandId, BrandUpdate request) {
        User admin = access.admin(access.user(current));
        if (request == null) throw BrandAccess.invalid("La solicitud es obligatoria.");
        if (request.name() != null && request.name().isBlank())
            throw BrandAccess.invalid("El nombre no puede estar vacío.");
        // La fila de la marca se bloquea antes de leer y validar la transición para que dos
        // administradores concurrentes no apliquen cambios sobre un estado obsoleto (ARCHITECTURE §13.2).
        BrandView existing = profiles.loadForUpdate(brandId);
        String next = request.status() == null ? null : request.status().toUpperCase();
        if (next != null) {
            if (!STATUSES.contains(next)) throw BrandAccess.invalidBrandState("El estado de marca no es válido.");
            if (!next.equals(existing.status())
                    && !TRANSITIONS.getOrDefault(existing.status(), Set.of()).contains(next))
                throw BrandAccess.invalidBrandState(
                        "Transición de marca no permitida: " + existing.status() + " -> " + next);
        }
        db.update("""
                update brands set name = coalesce(?, name), description = coalesce(?, description),
                logo_file_id = coalesce(?, logo_file_id), logo_path = coalesce(?, logo_path),
                status = coalesce(?, status) where id = ?
                """, request.name() == null ? null : request.name().trim(),
                request.description() == null ? null : trimToNull(request.description()),
                trimToNull(request.logoFileId()), trimToNull(request.logoPath()), next, brandId);
        if (next != null && !next.equals(existing.status()))
            audit.record(admin.id(), "BRAND_STATUS_CHANGED", "BRAND", brandId,
                    Map.of("from", existing.status(), "to", next));
        return profiles.load(brandId);
    }

    @Transactional
    public ProductView createProduct(CurrentUser current, UUID brandId, ProductCreate request) {
        access.admin(access.user(current));
        if (brandId == null) throw BrandAccess.brandNotFound();
        profiles.load(brandId);
        return products.create(brandId, request);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
