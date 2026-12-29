package app.ecoshop.backend.agent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Cuerpo de {@code POST /api/v1/agent/chat} (ARCHITECTURE §4.2).
 * {@code session_token} es {@code null} en el primer mensaje y entonces se exige {@code turnstile_token}.
 * La serialización usa {@code snake_case} global; el mensaje va de 1 a 500 caracteres. El historial
 * se acota antes de procesarlo: se rechaza por encima de {@value #MAX_HISTORY_ENTRIES} elementos y
 * el servicio solo conserva los últimos seis turnos válidos.
 */
public record ChatRequest(
        String sessionToken,
        String turnstileToken,
        String country,
        @NotBlank @Size(min = 1, max = 500) String message,
        @Size(max = MAX_HISTORY_ENTRIES) List<@Valid HistoryTurn> history,
        UUID productId) {

    /** Techo del historial aceptado; evita que un cliente obligue a redactar una lista arbitraria. */
    public static final int MAX_HISTORY_ENTRIES = 30;
}
