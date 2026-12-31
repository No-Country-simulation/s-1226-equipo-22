package app.ecoshop.backend.error;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final HttpStatus status;
    private final java.util.List<java.util.Map<String, Object>> details;
    private final Long retryAfterSeconds;

    public ApiException(ErrorCode code, HttpStatus status, String message) {
        this(code, status, message, null, null);
    }

    public ApiException(ErrorCode code, HttpStatus status, String message,
            java.util.List<java.util.Map<String, Object>> details) {
        this(code, status, message, details, null);
    }

    public ApiException(ErrorCode code, HttpStatus status, String message,
            java.util.List<java.util.Map<String, Object>> details, Long retryAfterSeconds) {
        super(message);
        this.code = code;
        this.status = status;
        this.details = details;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public java.util.List<java.util.Map<String, Object>> details() {
        return details;
    }

    public ErrorCode code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }

    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
