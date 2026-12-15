package app.ecoshop.backend.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Escribe el sobre de error común desde fuera del ciclo MVC, por ejemplo en la cadena de seguridad.
 */
@Component
public class ErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public ErrorResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            ErrorCode code,
            String message)
            throws IOException {
        Object attribute = request.getAttribute(RequestIdFilter.MDC_KEY);
        String requestId = attribute instanceof String value ? value : null;
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        if (requestId != null) {
            response.setHeader(RequestIdFilter.HEADER, requestId);
        }
        objectMapper.writeValue(response.getOutputStream(), ApiError.of(code.name(), message, requestId));
    }
}
