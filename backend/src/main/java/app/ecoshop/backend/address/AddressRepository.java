package app.ecoshop.backend.address;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Acceso a la tabla {@code addresses} con JDBC (ARCHITECTURE §15.1).
 */
@Repository
public class AddressRepository {

    private static final String SELECT_COLUMNS =
            "id, user_id, country, recipient_name, line1, line2, city, state_region, postal_code, phone, created_at, updated_at";

    private static final RowMapper<Address> ROW_MAPPER = (rs, rowNumber) -> new Address(
            rs.getObject("id", UUID.class),
            rs.getObject("user_id", UUID.class),
            rs.getString("country"),
            rs.getString("recipient_name"),
            rs.getString("line1"),
            rs.getString("line2"),
            rs.getString("city"),
            rs.getString("state_region"),
            rs.getString("postal_code"),
            rs.getString("phone"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant(),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbcTemplate;

    public AddressRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Address> findByUserId(UUID userId) {
        return jdbcTemplate.query(
                "SELECT " + SELECT_COLUMNS + " FROM addresses WHERE user_id = ? ORDER BY created_at",
                ROW_MAPPER,
                userId);
    }

    public Optional<Address> findById(UUID id) {
        List<Address> addresses = jdbcTemplate.query(
                "SELECT " + SELECT_COLUMNS + " FROM addresses WHERE id = ?", ROW_MAPPER, id);
        return addresses.stream().findFirst();
    }

    public void insert(
            UUID id,
            UUID userId,
            String country,
            String recipientName,
            String line1,
            String line2,
            String city,
            String stateRegion,
            String postalCode,
            String phone) {
        jdbcTemplate.update(
                """
                INSERT INTO addresses
                    (id, user_id, country, recipient_name, line1, line2, city, state_region, postal_code, phone)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                userId,
                country,
                recipientName,
                line1,
                line2,
                city,
                stateRegion,
                postalCode,
                phone);
    }

    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM addresses WHERE id = ?", id);
    }
}
