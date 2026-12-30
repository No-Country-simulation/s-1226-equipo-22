package app.ecoshop.backend.checkout;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.error.GlobalExceptionHandler;
import app.ecoshop.backend.error.RequestIdFilter;
import app.ecoshop.backend.security.CurrentUser;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Contrato público {@code POST /api/v1/checkout} y sobre de error (ARCHITECTURE §3.5, §6.2, §22). */
@WebMvcTest(controllers = CheckoutController.class)
@Import({RequestIdFilter.class, GlobalExceptionHandler.class})
class CheckoutControllerTest {

    private static final UUID SKU = UUID.fromString("0192f3a1-1111-7000-8000-000000000001");
    private static final UUID ADDRESS = UUID.fromString("0192f3a1-2222-7000-8000-000000000002");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CheckoutService service;
    @MockitoBean
    private CurrentUserProvider users;

    private static String body() {
        return """
                {"country":"MX","items":[{"sku_id":"%s","quantity":2}],
                 "shipping_address_id":"%s","payment_provider":"MERCADO_PAGO",
                 "expected_items":[{"sku_id":"%s","quantity":2,"unit_price":"349.00","line_total":"698.00"}],
                 "expected_shipping":"80.00","expected_total":{"amount":"778.00","currency":"MXN"}}
                """.formatted(SKU, ADDRESS, SKU);
    }

    private static CheckoutModels.Response response() {
        return new CheckoutModels.Response(UUID.fromString("0192f3a1-3333-7000-8000-000000000003"),
                "ECO-000001", "PENDING_PAYMENT", "MX", "MXN", List.of(),
                new CheckoutModels.Totals("698.00", "80.00", "778.00"),
                new CheckoutModels.Payment("MERCADO_PAGO", "PENDING", null, null, "https://mp.example/pay"),
                List.of(), new CheckoutModels.ImpactSummary("0.58", "0.44", "nota", "2026.1"),
                new CheckoutModels.ShippingAddress("Receptor", "Calle 1", null, "Ciudad", "Estado", "00000",
                        "5555555555"),
                Instant.now(), Instant.now(), Instant.now());
    }

    @Test
    void createsTheOrderAndReturns201WithRequestId() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.confirm(anyString(), any(), any())).thenReturn(response());

        mockMvc.perform(post("/api/v1/checkout").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.order_number").value("ECO-000001"))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.payment.redirect_url").value("https://mp.example/pay"))
                .andExpect(jsonPath("$.totals.total").value("778.00"));
    }

    @Test
    void missingIdempotencyKeyIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/checkout")
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    void withoutASessionReturns401() throws Exception {
        when(users.requireCurrentUser()).thenThrow(
                new ApiException(ErrorCode.UNAUTHENTICATED, HttpStatus.UNAUTHORIZED, "Authentication is required."));
        mockMvc.perform(post("/api/v1/checkout").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void priceChangeUsesTheErrorEnvelopeWithDetails() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.confirm(anyString(), any(), any())).thenThrow(new ApiException(ErrorCode.PRICE_CHANGED,
                HttpStatus.CONFLICT, "Cambió el precio.",
                List.of(Map.of("sku_id", SKU.toString(), "quantity", 2, "unit_price", "350.00"))));
        mockMvc.perform(post("/api/v1/checkout").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRICE_CHANGED"))
                .andExpect(jsonPath("$.error.details[0].sku_id").value(SKU.toString()));
    }
}
