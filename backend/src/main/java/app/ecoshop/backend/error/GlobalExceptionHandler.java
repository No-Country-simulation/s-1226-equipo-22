package app.ecoshop.backend.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        return error(ex.status(), ex.code().name(), ex.getMessage(), request);
    }

    @ExceptionHandler({
        MethodArgumentNotValidException.class,
        HttpMessageNotReadableException.class,
        IllegalArgumentException.class
    })
    ResponseEntity<ApiError> handleBadRequest(Exception ex, HttpServletRequest request) {
        return error(
                HttpStatus.BAD_REQUEST,
                ErrorCode.INVALID_REQUEST.name(),
                "The request is invalid.",
                request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> handleNotFound(NoResourceFoundException ex, HttpServletRequest request) {
        return error(
                HttpStatus.NOT_FOUND, ErrorCode.INVALID_REQUEST.name(), "The requested resource was not found.", request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error", ex);
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                ErrorCode.PERSISTENCE_ERROR.name(),
                "An unexpected error occurred.",
                request);
    }

    private static ResponseEntity<ApiError> error(
            HttpStatus status, String code, String message, HttpServletRequest request) {
        Object attribute = request.getAttribute(RequestIdFilter.MDC_KEY);
        String requestId = attribute instanceof String value ? value : null;
        return ResponseEntity.status(status)
                .header(RequestIdFilter.HEADER, requestId)
                .body(ApiError.of(code, message, requestId));
    }
}
