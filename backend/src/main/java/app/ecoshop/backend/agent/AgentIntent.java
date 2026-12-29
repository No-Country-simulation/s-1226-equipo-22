package app.ecoshop.backend.agent;

/**
 * Intención del agente (ARCHITECTURE §8). Enum cerrado, idéntico en todos los servicios.
 */
public enum AgentIntent {
    FAQ,
    PRODUCT_IMPACT,
    ALTERNATIVES,
    HUMAN_HANDOFF,
    OUT_OF_SCOPE
}
