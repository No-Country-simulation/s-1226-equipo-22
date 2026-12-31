package app.ecoshop.backend.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.health.LivenessController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@WebMvcTest(controllers = {LivenessController.class, ErrorEnvelopeTest.StubController.class})
@Import({RequestIdFilter.class, GlobalExceptionHandler.class, ErrorEnvelopeTest.StubController.class})
class ErrorEnvelopeTest {

    @Autowired
    private MockMvc mockMvc;

    @RestController
    static class StubController {

        @GetMapping("/test-errors/param")
        String requireParam(@RequestParam String country) {
            return country;
        }

        @GetMapping("/test-errors/header")
        String requireHeader(@RequestHeader("Idempotency-Key") String key) {
            return key;
        }

        @GetMapping("/test-errors/persistence")
        String persistenceError() {
            throw new QueryTimeoutException("db timeout");
        }

        @GetMapping("/test-errors/unexpected")
        String unexpectedError() {
            throw new IllegalStateException("boom");
        }

        @GetMapping("/test-errors/upload-size")
        String uploadSizeError() {
            throw new MaxUploadSizeExceededException(1024L);
        }
    }

    @Test
    void unknownRouteUsesCommonErrorEnvelope() throws Exception {
        mockMvc.perform(get("/this-route-does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").exists())
                .andExpect(jsonPath("$.error.request_id").exists());
    }

    @Test
    void unsupportedMethodReturnsInvalidRequestEnvelope() throws Exception {
        mockMvc.perform(post("/health/live"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.error.message").exists());
    }

    @Test
    void missingParameterAndHeaderReturnBadRequestEnvelope() throws Exception {
        mockMvc.perform(get("/test-errors/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));

        mockMvc.perform(get("/test-errors/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    void persistenceAndUnexpectedErrorsUseDistinctCodes() throws Exception {
        mockMvc.perform(get("/test-errors/persistence"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("PERSISTENCE_ERROR"));

        mockMvc.perform(get("/test-errors/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
    }

    @Test
    void multipartSizeExceededReturnsBadRequestEnvelope() throws Exception {
        mockMvc.perform(get("/test-errors/upload-size"))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.error.message").value(
                        "The uploaded file exceeds the configured size limit."));
    }
}
