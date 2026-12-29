package app.ecoshop.backend.checkout.quote;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.error.GlobalExceptionHandler;
import app.ecoshop.backend.error.RequestIdFilter;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = QuoteController.class)
@Import({QuoteErrorHandler.class, RequestIdFilter.class, GlobalExceptionHandler.class})
class QuoteControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private QuoteService service;
    @MockitoBean
    private CurrentUserProvider users;
    @MockitoBean
    private QuoteRateLimiter limiter;

    private static String body(UUID address) {
        String addressField = address == null ? "" : ", \"shipping_address_id\": \"" + address + "\"";
        return "{\"country\":\"MX\",\"lines\":[{\"sku_id\":\"" + UUID.randomUUID()
                + "\",\"quantity\":1}]" + addressField + "}";
    }

    @Test
    void returnsQuoteResponseWithRequestId() throws Exception {
        when(service.quote(any(), any())).thenReturn(new QuoteModels.Response("MX", "MXN", List.of(),
                new QuoteModels.Totals("0.00", null, null),
                new QuoteModels.ImpactSummary(null, null, "Estimado", null), true));
        mockMvc.perform(post("/api/v1/checkout/quote").contentType(MediaType.APPLICATION_JSON).content(body(null)))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.shipping_pending").value(true))
                .andExpect(jsonPath("$.impact_summary.method_note").value("Estimado"));
    }

    @Test
    void rateLimitReturns429WithRetryAfter() throws Exception {
        doThrow(new QuoteFailure(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Se alcanzó el límite."))
                .when(limiter).check(any());
        mockMvc.perform(post("/api/v1/checkout/quote").contentType(MediaType.APPLICATION_JSON).content(body(null)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void addressWithoutSessionReturns401() throws Exception {
        when(users.requireCurrentUser()).thenThrow(
                new ApiException(ErrorCode.UNAUTHENTICATED, HttpStatus.UNAUTHORIZED, "Authentication is required."));
        mockMvc.perform(post("/api/v1/checkout/quote").contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }
}
