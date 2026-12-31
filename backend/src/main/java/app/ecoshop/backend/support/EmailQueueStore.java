package app.ecoshop.backend.support;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class EmailQueueStore {
    public record Claim(UUID id, UUID lease, String recipient, String subject, String body, int attempts) {}
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public EmailQueueStore(JdbcTemplate db, ObjectMapper json) { this.db = db; this.json = json; }

    @Transactional
    public Optional<Claim> claim() {
        // Un lease vencido puede haber llegado al proveedor. Requiere revisión manual.
        db.update("""
            update email_outbox set status='FAILED', failed_at=now(), last_error_code='DELIVERY_UNCERTAIN',
                lease_token=null, lease_until=null
            where status='PENDING' and lease_until < now()
            """);
        UUID lease = UUID.randomUUID();
        var rows = db.query("""
            select id, to_address, payload->>'subject' as subject, payload->>'body' as body, attempts
            from email_outbox where status='PENDING' and lease_token is null
              and (next_attempt_at is null or next_attempt_at <= now()) and attempts < 5
            order by priority desc, created_at, id for update skip locked limit 1
            """, (rs, n) -> new Claim(rs.getObject("id", UUID.class), lease, rs.getString("to_address"),
                rs.getString("subject"), rs.getString("body"), rs.getInt("attempts") + 1));
        if (rows.isEmpty()) return Optional.empty();
        Claim claim = rows.getFirst();
        // Reserva compartida: como máximo una petición por segundo entre instancias.
        int gate = db.update("update email_dispatch_gate set next_at=now()+interval '1 second' where singleton=1 and next_at <= now()");
        if (gate == 0) return Optional.empty();
        db.update("""
            update email_outbox set lease_token=?, lease_until=now()+interval '2 minutes', attempts=attempts+1
            where id=?
            """, lease, claim.id());
        return Optional.of(claim);
    }
    public void sent(Claim claim) {
        db.update("""
            update email_outbox set status='SENT', sent_at=now(), lease_token=null, lease_until=null,
                last_error_code=null where id=? and lease_token=? and status='PENDING'
            """, claim.id(), claim.lease());
    }
    public void failed(Claim claim, String code) {
        db.update("""
            update email_outbox set status='FAILED', failed_at=now(), last_error_code=?,
                lease_token=null, lease_until=null where id=? and lease_token=? and status='PENDING'
            """, code, claim.id(), claim.lease());
    }
    public void retry(Claim claim, Duration delay) {
        db.update("""
            update email_outbox set next_attempt_at=now()+(? * interval '1 second'),
                last_error_code='PROVIDER_RATE_LIMIT', lease_token=null, lease_until=null
            where id=? and lease_token=? and status='PENDING'
            """, delay.toSeconds(), claim.id(), claim.lease());
    }
}
