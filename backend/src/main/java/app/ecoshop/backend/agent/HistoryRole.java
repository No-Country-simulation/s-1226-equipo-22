package app.ecoshop.backend.agent;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Rol de un turno de historial (ARCHITECTURE §4.2, §5). Los nombres de serialización son
 * minúsculas para coincidir con el contrato: {@code user} y {@code assistant}.
 */
public enum HistoryRole {
    @JsonProperty("user")
    USER,
    @JsonProperty("assistant")
    ASSISTANT
}
