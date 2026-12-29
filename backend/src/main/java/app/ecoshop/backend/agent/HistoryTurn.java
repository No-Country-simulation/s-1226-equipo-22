package app.ecoshop.backend.agent;

import jakarta.validation.constraints.Size;

/**
 * Un turno del historial del chat (ARCHITECTURE §4.2, §5). Se trata como entrada no confiable: los
 * turnos inválidos se descartan durante la normalización. Solo se admiten los roles {@code user} y
 * {@code assistant}, y el texto se acota a 500 caracteres para no procesar entradas abusivas.
 */
public record HistoryTurn(HistoryRole role, @Size(max = 500) String text) {}
