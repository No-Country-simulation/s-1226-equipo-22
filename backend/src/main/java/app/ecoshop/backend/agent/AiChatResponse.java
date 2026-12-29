package app.ecoshop.backend.agent;

import java.util.List;

/**
 * Respuesta de éxito del IA Core (ARCHITECTURE §5.1). Todas las claves de primer nivel son
 * obligatorias; {@code escalationReasons} solo puede traer motivos semánticos.
 */
public record AiChatResponse(
        String requestId,
        String answer,
        AgentIntent intent,
        Confidence confidence,
        List<String> usedContextIds,
        List<EscalationReason> escalationReasons) {}
