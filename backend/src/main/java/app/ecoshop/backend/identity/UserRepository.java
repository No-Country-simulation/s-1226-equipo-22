package app.ecoshop.backend.identity;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Acceso a la tabla {@code users} con JDBC (sin ORM, ARCHITECTURE §15.1).
 */
@Repository
public class UserRepository {

    private static final String SELECT_COLUMNS =
            "id, auth_subject, email, email_verified, display_name, is_platform_admin, created_at, updated_at";

    private static final RowMapper<User> ROW_MAPPER = (rs, rowNumber) -> new User(
            rs.getObject("id", UUID.class),
            rs.getString("auth_subject"),
            rs.getString("email"),
            rs.getBoolean("email_verified"),
            rs.getString("display_name"),
            rs.getBoolean("is_platform_admin"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant(),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbcTemplate;

    public UserRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<User> findByAuthSubject(String authSubject) {
        List<User> users = jdbcTemplate.query(
                "SELECT " + SELECT_COLUMNS + " FROM users WHERE auth_subject = ? AND deleted_at IS NULL",
                ROW_MAPPER,
                authSubject);
        return users.stream().findFirst();
    }

    public Optional<User> findById(UUID id) {
        List<User> users = jdbcTemplate.query(
                "SELECT " + SELECT_COLUMNS + " FROM users WHERE id = ? AND deleted_at IS NULL", ROW_MAPPER, id);
        return users.stream().findFirst();
    }

    public int insertIfAbsent(UUID id, String authSubject, String email, boolean emailVerified) {
        return jdbcTemplate.update(
                """
                INSERT INTO users (id, auth_subject, email, email_verified)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (auth_subject) DO NOTHING
                """,
                id,
                authSubject,
                email,
                emailVerified);
    }

    public int reactivateByAuthSubject(String authSubject, String email, boolean emailVerified) {
        return jdbcTemplate.update(
                """
                UPDATE users
                   SET deleted_at = NULL, email = ?, email_verified = ?
                 WHERE auth_subject = ? AND deleted_at IS NOT NULL
                """,
                email,
                emailVerified,
                authSubject);
    }

    public void updateIdentity(UUID id, String email, boolean emailVerified) {
        jdbcTemplate.update(
                "UPDATE users SET email = ?, email_verified = ? WHERE id = ?", email, emailVerified, id);
    }

    public void updateDisplayName(UUID id, String displayName) {
        jdbcTemplate.update("UPDATE users SET display_name = ? WHERE id = ?", displayName, id);
    }
}
