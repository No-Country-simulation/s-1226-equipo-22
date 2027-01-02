package app.ecoshop.backend.brand;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.brand.BrandModels.BrandRegistration;
import app.ecoshop.backend.brand.BrandModels.BrandUpdate;
import app.ecoshop.backend.brand.BrandModels.BrandView;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.security.CurrentUser;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Perfil y registro de marca (ARCHITECTURE §3.3, §13.2). El registro crea la marca en
 * {@code PENDING_APPROVAL}; la plataforma la aprueba antes de publicar productos. El slug es
 * único global, se deriva del nombre cuando no se envía y no cambia tras la creación.
 */
@Service
public class BrandProfileService {

    private static final String COLUMNS = "id, slug, name, description, logo_file_id, logo_path, status, created_at, updated_at";

    private final JdbcTemplate db;
    private final BrandAccess access;
    private final AuditService audit;

    public BrandProfileService(JdbcTemplate db, BrandAccess access, AuditService audit) {
        this.db = db;
        this.access = access;
        this.audit = audit;
    }

    @Transactional
    public BrandView register(CurrentUser current, BrandRegistration request) {
        User user = access.user(current);
        if (request == null) throw BrandAccess.invalid("La solicitud es obligatoria.");
        BrandView brand = create(request.name(), request.slug(), request.description(),
                request.logoFileId(), request.logoPath(), "PENDING_APPROVAL");
        // La única marca por cuenta se garantiza con el índice único de brand_members(user_id):
        // la inserción es atómica y, ante una carrera, solo una transacción confirma la membresía.
        int inserted = db.update("""
                insert into brand_members (id, brand_id, user_id, role) values (?, ?, ?, ?)
                on conflict do nothing
                """, UuidV7.generate(), brand.id(), user.id(), "OWNER");
        if (inserted == 0)
            throw BrandAccess.invalidBrandState("La cuenta ya pertenece a una marca.");
        audit.record(user.id(), "BRAND_REGISTERED", "BRAND", brand.id(), Map.of("slug", brand.slug()));
        return brand;
    }

    /** Crea una marca con el slug único resuelto. La plataforma la crea aprobada; el registro queda pendiente. */
    @Transactional
    public BrandView create(String name, String slug, String description, String logoFileId, String logoPath,
            String status) {
        if (blank(name)) throw BrandAccess.invalid("El nombre de la marca es obligatorio.");
        String resolved = resolveSlug(slug, name);
        UUID brandId = UuidV7.generate();
        db.update("""
                insert into brands (id, slug, name, description, logo_file_id, logo_path, status)
                values (?, ?, ?, ?, ?, ?, ?)
                """, brandId, resolved, name.trim(), trimToNull(description), trimToNull(logoFileId),
                trimToNull(logoPath), status);
        return load(brandId);
    }

    @Transactional(readOnly = true)
    public BrandView get(CurrentUser current) {
        return load(access.ownBrand(access.user(current)));
    }

    @Transactional
    public BrandView update(CurrentUser current, BrandUpdate request) {
        User user = access.user(current);
        UUID brandId = access.ownBrand(user);
        if (request == null) throw BrandAccess.invalid("La solicitud es obligatoria.");
        if (request.status() != null)
            throw BrandAccess.invalid("El estado de la marca lo gestiona la plataforma.");
        if (request.name() != null && blank(request.name())) throw BrandAccess.invalid("El nombre no puede estar vacío.");
        db.update("""
                update brands set name = coalesce(?, name), description = coalesce(?, description),
                logo_file_id = coalesce(?, logo_file_id), logo_path = coalesce(?, logo_path) where id = ?
                """, request.name() == null ? null : request.name().trim(),
                request.description() == null ? null : trimToNull(request.description()),
                trimToNull(request.logoFileId()), trimToNull(request.logoPath()), brandId);
        audit.record(user.id(), "BRAND_UPDATED", "BRAND", brandId, Map.of());
        return load(brandId);
    }

    @Transactional(readOnly = true)
    public List<BrandView> list(String status) {
        String sql = "select " + COLUMNS + " from brands"
                + (status == null || status.isBlank() ? "" : " where status = ?")
                + " order by created_at desc, id";
        return status == null || status.isBlank()
                ? db.query(sql, BrandProfileService::map)
                : db.query(sql, BrandProfileService::map, status.toUpperCase());
    }

    @Transactional(readOnly = true)
    public BrandView load(UUID brandId) {
        List<BrandView> brands = db.query("select " + COLUMNS + " from brands where id = ?",
                BrandProfileService::map, brandId);
        if (brands.isEmpty()) throw BrandAccess.brandNotFound();
        return brands.getFirst();
    }

    /**
     * Carga la marca bloqueando su fila ({@code SELECT ... FOR UPDATE}). Las transiciones
     * administrativas de estado leen y validan la transición bajo este bloqueo para que dos
     * administradores concurrentes no apliquen cambios sobre un estado obsoleto (ARCHITECTURE §13.2).
     */
    @Transactional
    public BrandView loadForUpdate(UUID brandId) {
        List<BrandView> brands = db.query("select " + COLUMNS + " from brands where id = ? for update",
                BrandProfileService::map, brandId);
        if (brands.isEmpty()) throw BrandAccess.brandNotFound();
        return brands.getFirst();
    }

    private String resolveSlug(String requested, String name) {
        if (requested != null && !requested.isBlank()) {
            String slug = Slugs.slugify(requested);
            if (slug.isEmpty()) throw BrandAccess.invalid("El slug no es válido.");
            if (slugExists(slug)) throw BrandAccess.slugExists();
            return slug;
        }
        String base = Slugs.slugify(name);
        if (base.isEmpty()) throw BrandAccess.invalid("El nombre no produce un slug válido.");
        if (!slugExists(base)) return base;
        for (int suffix = 2; suffix <= 50; suffix++) {
            String candidate = base + "-" + suffix;
            if (!slugExists(candidate)) return candidate;
        }
        throw BrandAccess.slugExists();
    }

    private boolean slugExists(String slug) {
        return Boolean.TRUE.equals(db.queryForObject(
                "select exists (select 1 from brands where slug = ?)", Boolean.class, slug));
    }

    private static BrandView map(ResultSet rs, int rowNumber) throws SQLException {
        return new BrandView(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                rs.getString("description"), rs.getString("logo_file_id"), rs.getString("logo_path"),
                rs.getString("status"), instant(rs.getObject("created_at", OffsetDateTime.class)),
                instant(rs.getObject("updated_at", OffsetDateTime.class)));
    }

    private static java.time.Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
