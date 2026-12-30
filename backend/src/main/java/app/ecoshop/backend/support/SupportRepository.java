package app.ecoshop.backend.support;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SupportRepository {
    public record Request(UUID id, String email, String name, String message, String country, String status,
            OffsetDateTime createdAt, OffsetDateTime updatedAt) {}

    private final JdbcTemplate db;

    public SupportRepository(JdbcTemplate db) {
        this.db = db;
    }

    public void insert(UUID id, String email, String name, String message, String country) {
        db.update("""
                insert into support_requests (id, email, name, message, country, status)
                values (?, ?, ?, ?, ?, 'OPEN')
                """, id, email, name, message, country);
    }

    public Optional<Request> find(UUID id, boolean lock) {
        return db.query("""
                select id, email, name, message, country, status, created_at, updated_at
                from support_requests where id = ?
                """ + (lock ? " for update" : ""), (rs, row) -> new Request(
                rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("name"),
                rs.getString("message"), rs.getString("country"), rs.getString("status"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class)), id)
                .stream().findFirst();
    }

    public boolean closeOpen(UUID id, String key, String hash) {
        return db.update("update support_requests set status = 'CLOSED', closed_at = now(), closure_key=?, closure_hash=? where id = ? and status = 'OPEN'",
                key, hash, id) == 1;
    }
}
