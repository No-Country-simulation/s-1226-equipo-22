package app.ecoshop.backend.agent;

/**
 * Un turno del historial del chat (ARCHITECTURE §4.2, §5). Se trata como entrada no confiable: los
 * turnos inválidos se descartan durante la normalización, por eso no lleva restricciones de Bean
 * Validation. Solo se admiten los roles {@code user} y {@code assistant}.
 */
public record HistoryTurn(HistoryRole role, String text) {}
