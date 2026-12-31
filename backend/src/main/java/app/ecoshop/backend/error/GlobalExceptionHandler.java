package app.ecoshop.backend.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        Object requestIdValue = request.getAttribute(RequestIdFilter.MDC_KEY);
        String requestId = requestIdValue instanceof String value ? value : null;
        var response = ResponseEntity.status(ex.status());
        if (requestId != null) response.header(RequestIdFilter.HEADER, requestId);
        if (ex.retryAfterSeconds() != null) response.header("Retry-After", ex.retryAfterSeconds().toString());
        ApiError body = ex.details() == null
                ? ApiError.of(ex.code().name(), ex.getMessage(), requestId)
                : ApiError.of(ex.code().name(), ex.getMessage(), ex.details(), requestId);
        return response.body(body);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiError> handleUnauthenticated(AuthenticationException ex, HttpServletRequest request) {
        return error(
                HttpStatus.UNAUTHORIZED,
                ErrorCode.UNAUTHENTICATED.name(),
                "Authentication is required.",
                request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> handleForbidden(AccessDeniedException ex, HttpServletRequest request) {
        return error(
                HttpStatus.FORBIDDEN,
                ErrorCode.FORBIDDEN.name(),
                "Access is denied.",
                request);
    }

    @ExceptionHandler({
        MethodArgumentNotValidException.class,
        HandlerMethodValidationException.class,
        HttpMessageNotReadableException.class,
        MissingServletRequestParameterException.class,
        MissingRequestHeaderException.class,
        MethodArgumentTypeMismatchException.class,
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
                HttpStatus.NOT_FOUND,
                ErrorCode.RESOURCE_NOT_FOUND.name(),
                "The requested resource was not found.",
                request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> handleMethodNotAllowed(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return error(
                HttpStatus.METHOD_NOT_ALLOWED,
                ErrorCode.INVALID_REQUEST.name(),
                "The HTTP method is not supported for this endpoint.",
                request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiError> handleUnsupportedMediaType(
            HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return error(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                ErrorCode.INVALID_REQUEST.name(),
                "The request content type is not supported.",
                request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiError> handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return error(
                HttpStatus.BAD_REQUEST,
                ErrorCode.INVALID_REQUEST.name(),
                "The uploaded file exceeds the configured size limit.",
                request);
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiError> handlePersistence(DataAccessException ex, HttpServletRequest request) {
        log.error("Persistence error", ex);
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                ErrorCode.PERSISTENCE_ERROR.name(),
                "A persistence error occurred.",
                request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error", ex);
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                ErrorCode.INTERNAL_ERROR.name(),
                "An unexpected error occurred.",
                request);
    }

    private static ResponseEntity<ApiError> error(
            HttpStatus status, String code, String message, HttpServletRequest request) {
        Object attribute = request.getAttribute(RequestIdFilter.MDC_KEY);
        String requestId = attribute instanceof String value ? value : null;
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status);
        if (requestId != null) {
            builder.header(RequestIdFilter.HEADER, requestId);
        }
        return builder.body(ApiError.of(code, message, requestId));
    }
}
