package app.ecoshop.backend.agent;

import java.util.List;
import java.util.UUID;

/**
 * Petición normalizada Backend → IA Core: {@code POST /api/v1/ai/chat} (ARCHITECTURE §5).
 * Solo contiene mensajes ya redactados y contexto público de la tienda; nunca datos del usuario.
 */
public record AiChatRequest(
        UUID requestId,
        String locale,
        String country,
        String message,
        List<HistoryTurn> history,
        List<AiContextBlock> contextBlocks) {}
