package app.ecoshop.backend.audit;

import app.ecoshop.backend.common.UuidV7;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Registra al actor de acciones sensibles en {@code audit_log} (ARCHITECTURE §13.3).
 * La traza incluye actor, acción y entidad; nunca tokens ni secretos.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void record(UUID actorId, String action, String entityType, UUID entityId, Map<String, Object> metadata) {
        jdbcTemplate.update(
                """
                INSERT INTO audit_log (id, actor_id, action, entity_type, entity_id, metadata)
                VALUES (?, ?, ?, ?, ?, ?::jsonb)
                """,
                UuidV7.generate(),
                actorId,
                action,
                entityType,
                entityId,
                serialize(metadata));
        log.info("audit actor_id={} action={} entity_type={} entity_id={}", actorId, action, entityType, entityId);
    }

    private String serialize(Map<String, Object> metadata) {
        try {
            return objectMapper.writeValueAsString(metadata == null ? Map.of() : metadata);
        } catch (JacksonException ex) {
            log.warn("Could not serialize audit metadata");
            return "{}";
        }
    }
}
