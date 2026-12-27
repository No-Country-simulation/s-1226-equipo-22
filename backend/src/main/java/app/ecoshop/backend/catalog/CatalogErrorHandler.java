package app.ecoshop.backend.catalog;

import app.ecoshop.backend.error.ApiError;
import app.ecoshop.backend.error.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = CatalogController.class)
public class CatalogErrorHandler {
    @ExceptionHandler(CatalogFailure.class)
    ResponseEntity<ApiError> handle(CatalogFailure failure, HttpServletRequest request) {
        String id = (String) request.getAttribute(RequestIdFilter.MDC_KEY);
        var response = ResponseEntity.status(failure.status());
        if (id != null) response.header(RequestIdFilter.HEADER, id);
        return response.body(ApiError.of(failure.code(), failure.getMessage(), id));
    }
}
