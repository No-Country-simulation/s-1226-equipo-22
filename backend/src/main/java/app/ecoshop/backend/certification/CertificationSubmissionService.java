package app.ecoshop.backend.certification;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class CertificationSubmissionService {
    private static final Set<String> TYPES = Set.of("FAIR_TRADE", "CARBON_NEUTRAL", "ECOLABEL", "LCA_REPORT");
    private final CurrentUserProvider identity;
    private final UserRepository users;
    private final JdbcTemplate db;
    private final PrivateCertificationUpload upload;
    public CertificationSubmissionService(CurrentUserProvider identity, UserRepository users, JdbcTemplate db,
            PrivateCertificationUpload upload) {
        this.identity = identity; this.users = users; this.db = db; this.upload = upload;
    }
    private UUID brand() {
        var current = identity.requireCurrentUser();
        var user = users.findByAuthSubject(current.subject()).orElseThrow(this::denied);
        var brands = db.queryForList("""
            select brand_id from brand_members where user_id=? and role in ('OWNER','MANAGER') order by brand_id
            """, UUID.class, user.id());
        if (brands.size() != 1) throw denied();
        return brands.getFirst();
    }
    @Transactional(readOnly = true)
    public List<CertificationQueryService.Summary> list() {
        UUID brand = brand();
        return db.query("""
            select id, brand_id, type, status, issuer, certificate_number, valid_until, reject_reason
            from certifications where brand_id=? order by created_at desc, id
            """, (rs, n) -> new CertificationQueryService.Summary(rs.getObject("id", UUID.class),
            rs.getObject("brand_id", UUID.class), rs.getString("type"), rs.getString("status"),
            rs.getString("issuer"), rs.getString("certificate_number"), rs.getObject("valid_until", LocalDate.class),
            rs.getString("reject_reason")), brand);
    }
    @Transactional
    public UUID submit(String type, String issuer, String number, LocalDate until, MultipartFile file) {
        UUID brand = brand();
        if (type == null || !TYPES.contains(type) || issuer == null || issuer.isBlank() || number == null
                || number.isBlank() || until == null || file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST, "Invalid certification.");
        }
        var stored = upload.store(brand, file);
        UUID id = UuidV7.generate();
        db.update("""
            insert into certifications(id, brand_id, type, status, issuer, certificate_number, valid_until,
                document_file_id, document_path) values (?, ?, ?, 'PENDING_REVIEW', ?, ?, ?, ?, ?)
            """, id, brand, type, issuer.trim(), number.trim(), until, stored.id(), stored.path());
        return id;
    }
    private ApiException denied() {
        return new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied.");
    }
}
