package app.ecoshop.backend.agent;

/**
 * Motivos de escalamiento (ARCHITECTURE §8.2). Los tres primeros los produce el IA Core en una
 * respuesta de éxito; los técnicos los añade el Backend al traducir fallos de integración.
 */
public enum EscalationReason {
    // Semánticos (IA Core)
    LOW_CONFIDENCE,
    NO_CONTEXT_FOUND,
    OUT_OF_SCOPE,
    // Técnicos / integración (Backend)
    AI_TIMEOUT,
    AI_UNAVAILABLE,
    INVALID_AI_RESPONSE
}
