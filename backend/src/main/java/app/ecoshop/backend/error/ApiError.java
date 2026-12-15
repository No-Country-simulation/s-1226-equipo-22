package app.ecoshop.backend.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(ErrorBody error) {

    public static ApiError of(String code, String message, String requestId) {
        return new ApiError(new ErrorBody(code, message, null, requestId));
    }

    public static ApiError of(
            String code, String message, List<Map<String, Object>> details, String requestId) {
        return new ApiError(new ErrorBody(code, message, details, requestId));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ErrorBody(
            String code, String message, List<Map<String, Object>> details, String requestId) {}
}
