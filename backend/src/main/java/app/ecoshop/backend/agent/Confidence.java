package app.ecoshop.backend.agent;

/**
 * Confianza del agente (ARCHITECTURE §5.1). Compartida entre el contrato del IA Core y el
 * contrato público; {@code global} es el mínimo de {@code intent} y {@code grounding}.
 */
public record Confidence(double intent, double grounding, double global) {}
