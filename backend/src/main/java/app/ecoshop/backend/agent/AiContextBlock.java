package app.ecoshop.backend.agent;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * Bloque de contexto entregado al IA Core (ARCHITECTURE §5). {@code data} se serializa siempre
 * (aunque sea {@code null}) porque el contrato del IA Core lo exige como clave presente.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record AiContextBlock(
        String id,
        ContextBlockType type,
        String title,
        String text,
        Map<String, Object> data) {}
