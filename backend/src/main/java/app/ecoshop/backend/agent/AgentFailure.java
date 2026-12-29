package app.ecoshop.backend.agent;

import org.springframework.http.HttpStatus;

/**
 * Fallo de la puerta del agente que se traduce al sobre de error común (ARCHITECTURE §22).
 * {@code retryAfterSeconds} solo se usa en {@code 429 RATE_LIMITED}.
 */
public class AgentFailure extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Integer retryAfterSeconds;

    public AgentFailure(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public AgentFailure(HttpStatus status, String code, String message, Integer retryAfterSeconds) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
