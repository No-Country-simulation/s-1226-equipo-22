package app.ecoshop.backend.error;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final HttpStatus status;
    private final java.util.List<java.util.Map<String, Object>> details;

    public ApiException(ErrorCode code, HttpStatus status, String message) {
        this(code, status, message, null);
    }

    public ApiException(ErrorCode code, HttpStatus status, String message,
            java.util.List<java.util.Map<String, Object>> details) {
        super(message);
        this.code = code;
        this.status = status;
        this.details = details;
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
}
