package app.ecoshop.backend.agent;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Respuesta pública del chat (ARCHITECTURE §6.3). Todas las claves se serializan siempre, incluso
 * cuando son {@code null}, para mantener un contrato estable (por eso {@code @JsonInclude(ALWAYS)}
 * sobre el {@code non_null} global).
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ChatResponse(
        String sessionToken,
        ChatStatus status,
        String answer,
        AgentIntent intent,
        Confidence confidence,
        List<EscalationReason> escalationReasons,
        Handoff handoff,
        List<Source> sources) {

    /** {@code handoff.offered} es derivado: {@code status != ANSWERED} (ARCHITECTURE §2, §15.7). */
    public record Handoff(boolean offered) {}

    /** Origen citado en la respuesta; {@code id} coincide con el de un bloque de contexto enviado. */
    public record Source(ContextBlockType type, String id, String title) {}
}
