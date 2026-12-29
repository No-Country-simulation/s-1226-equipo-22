package app.ecoshop.backend.agent;

import app.ecoshop.backend.common.UuidV7;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Registro de interacciones del agente en {@code agent_interactions} (ARCHITECTURE §15.6, §15.8).
 * Guarda solo el mensaje ya redactado y métricas de la interacción; el mensaje original nunca se
 * persiste ni se registra en logs. La fila se purga a los 30 días con {@link #purgeExpired()}.
 */
@Repository
public class AgentInteractionRepository {

    /** Días que se conserva una interacción antes de purgarla (ARCHITECTURE §15.6). */
    private static final int RETENTION_DAYS = 30;

    private static final Logger log = LoggerFactory.getLogger(AgentInteractionRepository.class);

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public AgentInteractionRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Datos que se conservan de una interacción terminada. */
    public record Interaction(
            String country,
            AgentIntent intent,
            Double confidenceGlobal,
            ChatStatus status,
            List<EscalationReason> escalationReasons,
            int latencyMs,
            String messageRedacted) {}

    /** Inserta la interacción con identificador UUID v7 y los motivos serializados como JSONB. */
    public void record(Interaction interaction) {
        jdbc.update("""
                INSERT INTO agent_interactions
                    (id, country, intent, confidence_global, status, escalation_reasons, latency_ms, message_redacted)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """,
                UuidV7.generate(),
                interaction.country(),
                interaction.intent() == null ? null : interaction.intent().name(),
                confidence(interaction.confidenceGlobal()),
                interaction.status() == null ? null : interaction.status().name(),
                serialize(interaction.escalationReasons()),
                interaction.latencyMs(),
                interaction.messageRedacted());
    }

    /**
     * Elimina las interacciones con más de {@value #RETENTION_DAYS} días (ARCHITECTURE §15.6). La
     * ejecuta la tarea programada de retención; devuelve el número de filas eliminadas.
     */
    public int purgeExpired() {
        return jdbc.update("DELETE FROM agent_interactions WHERE occurred_at < now() - interval '"
                + RETENTION_DAYS + " days'");
    }

    private static BigDecimal confidence(Double value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP);
    }

    private String serialize(List<EscalationReason> reasons) {
        List<String> names = reasons == null ? List.of() : reasons.stream().map(EscalationReason::name).toList();
        try {
            return json.writeValueAsString(names);
        } catch (JacksonException ex) {
            log.warn("No se pudieron serializar los motivos de escalamiento del agente");
            return "[]";
        }
    }
}
