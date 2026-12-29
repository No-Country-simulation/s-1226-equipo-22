package app.ecoshop.backend.agent;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Puerta Backend del agente: {@code POST /api/v1/agent/chat} (ARCHITECTURE §4.2, §6.3).
 * El navegador solo conoce este endpoint; la ruta pública ya está declarada en
 * {@code SecurityConfig}. La IP del cliente se resuelve a partir de la cabecera de proxy.
 */
@RestController
@RequestMapping("/api/v1")
public class AgentChatController {

    private final AgentService service;

    public AgentChatController(AgentService service) {
        this.service = service;
    }

    @PostMapping("/agent/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request, HttpServletRequest httpRequest) {
        return service.chat(request, clientIp(httpRequest));
    }

    /**
     * IP del cliente detrás del proxy de Render. Se toma la <b>última</b> entrada de
     * {@code X-Forwarded-For}: es la que añade el proxy de confianza al recibir la conexión,
     * mientras que las entradas previas las puede escribir el cliente y no sirven para el límite
     * por IP. Si la cabecera no trae ningún valor utilizable se usa la dirección de la conexión.
     */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.lastIndexOf(',');
            String candidate = (comma >= 0 ? forwarded.substring(comma + 1) : forwarded).trim();
            if (!candidate.isEmpty()) {
                return candidate;
            }
        }
        return request.getRemoteAddr();
    }
}
