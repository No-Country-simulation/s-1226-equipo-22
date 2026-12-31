package app.ecoshop.backend.certification;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import app.ecoshop.backend.common.UuidV7;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class CertificationRepository {
    public record Certification(UUID id, UUID brandId, String type, String status, String issuer,
            String certificateNumber, LocalDate validUntil, String documentFileId, String documentPath,
            String rejectReason, UUID reviewedBy, OffsetDateTime reviewedAt) {}

    private static final String COLUMNS = "id, brand_id, type, status, issuer, certificate_number, "
            + "valid_until, document_file_id, document_path, reject_reason, reviewed_by, reviewed_at";
    private static final RowMapper<Certification> MAPPER = (rs, row) -> new Certification(
            rs.getObject("id", UUID.class), rs.getObject("brand_id", UUID.class), rs.getString("type"),
            rs.getString("status"), rs.getString("issuer"), rs.getString("certificate_number"),
            rs.getObject("valid_until", LocalDate.class), rs.getString("document_file_id"),
            rs.getString("document_path"), rs.getString("reject_reason"), rs.getObject("reviewed_by", UUID.class),
            rs.getObject("reviewed_at", OffsetDateTime.class));
    private final JdbcTemplate db;

    public CertificationRepository(JdbcTemplate db) { this.db = db; }

    public List<Certification> pending() {
        return db.query("select " + COLUMNS + " from certifications where status = 'PENDING_REVIEW' order by created_at, id", MAPPER);
    }

    public Optional<Certification> find(UUID id, boolean lock) {
        return db.query("select " + COLUMNS + " from certifications where id = ?" + (lock ? " for update" : ""), MAPPER, id)
                .stream().findFirst();
    }

    public List<UUID> expired() {
        return db.query("select id from certifications where status = 'VERIFIED' and valid_until < current_date order by id",
                (rs, row) -> rs.getObject(1, UUID.class));
    }

    public List<UUID> products(UUID certificationId) {
        return db.query("""
                select pc.product_id from product_certifications pc
                join products p on p.id = pc.product_id
                join certifications c on c.id = pc.certification_id and c.brand_id = p.brand_id
                where c.id = ? order by pc.product_id
                """, (rs, row) -> rs.getObject(1, UUID.class), certificationId);
    }

    public boolean expire(UUID id) {
        return db.update("""
                update certifications set status = 'EXPIRED'
                where id = ? and status = 'VERIFIED' and valid_until < current_date
                """, id) == 1;
    }

    public void appendHistory(UUID id, UUID actor, String decision) {
        // El llamador mantiene bloqueada la certificación durante la transacción.
        db.update("""
                insert into certification_review_history
                    (id, certification_id, sequence, decision, snapshot, actor_id)
                select ?, c.id,
                    coalesce((select max(h.sequence) from certification_review_history h where h.certification_id = c.id), 0) + 1,
                    ?, jsonb_build_object('status', c.status, 'issuer', c.issuer,
                        'certificate_number', c.certificate_number, 'valid_until', c.valid_until, 'reject_reason', c.reject_reason), ?
                from certifications c where c.id = ?
                """, UuidV7.generate(), decision, actor, id);
    }

    public void updateReview(UUID id, String status, String issuer, String number, LocalDate validUntil,
            String reason, UUID actor) {
        db.update("""
                update certifications set status = ?, issuer = ?, certificate_number = ?, valid_until = ?,
                    reject_reason = ?, reviewed_by = ?, reviewed_at = now()
                where id = ? and status = 'PENDING_REVIEW'
                """, status, issuer, number, validUntil, reason, actor, id);
    }

    public void appendReviewHistory(UUID id, UUID actor, String decision, String snapshot) {
        db.update("""
                insert into certification_review_history
                    (id, certification_id, sequence, decision, snapshot, actor_id)
                select ?, c.id,
                    coalesce((select max(h.sequence) from certification_review_history h where h.certification_id = c.id), 0) + 1,
                    ?, ?::jsonb, ? from certifications c where c.id = ?
                """, UuidV7.generate(), decision, snapshot, actor, id);
    }
}
