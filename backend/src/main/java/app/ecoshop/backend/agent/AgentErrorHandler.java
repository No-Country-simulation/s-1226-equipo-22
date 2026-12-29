package app.ecoshop.backend.agent;

import app.ecoshop.backend.error.ApiError;
import app.ecoshop.backend.error.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Traduce {@link AgentFailure} al sobre de error común y añade {@code Retry-After} en
 * {@code 429 RATE_LIMITED} (ARCHITECTURE §22).
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = AgentChatController.class)
public class AgentErrorHandler {

    @ExceptionHandler(AgentFailure.class)
    ResponseEntity<ApiError> handle(AgentFailure failure, HttpServletRequest request) {
        String id = (String) request.getAttribute(RequestIdFilter.MDC_KEY);
        var builder = ResponseEntity.status(failure.status());
        if (id != null) {
            builder.header(RequestIdFilter.HEADER, id);
        }
        if (failure.retryAfterSeconds() != null) {
            builder.header("Retry-After", failure.retryAfterSeconds().toString());
        }
        return builder.body(ApiError.of(failure.code(), failure.getMessage(), id));
    }
}
