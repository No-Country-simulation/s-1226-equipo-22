package app.ecoshop.backend.agent;

/**
 * Tipo de bloque de contexto entregado al IA Core (ARCHITECTURE §5, §8).
 */
public enum ContextBlockType {
    FAQ,
    PRODUCT_IMPACT,
    ALTERNATIVES,
    POLICY
}
