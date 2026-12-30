package app.ecoshop.backend.checkout;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Contrato público de lectura de pedidos y sincronización de pago (§3.2, §6.2, §10.5, §22). */
@WebMvcTest(controllers = OrderController.class)
@Import({RequestIdFilter.class, GlobalExceptionHandler.class})
class OrderControllerTest {

    private static final UUID ORDER = UUID.fromString("0192f3a1-4444-7000-8000-000000000004");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderPaymentService service;
    @MockitoBean
    private CurrentUserProvider users;

    private static CheckoutModels.Response response(String status) {
        return new CheckoutModels.Response(ORDER, "ECO-000001", status, "MX", "MXN", List.of(),
                new CheckoutModels.Totals("698.00", "80.00", "778.00"),
                new CheckoutModels.Payment("MERCADO_PAGO", "APPROVED", "credit_card", Instant.now(), null),
                List.of(), new CheckoutModels.ImpactSummary("0.58", "0.44", "nota", "2026.1"),
                new CheckoutModels.ShippingAddress("Receptor", "Calle 1", null, "Ciudad", "Estado", "00000",
                        "5555555555"),
                Instant.now(), Instant.now(), Instant.now());
    }

    @Test
    void returnsTheCanonicalOrderAfterVerifyingThePayment() throws Exception {
        when(users.requireCustomer()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.sync(any(), any())).thenReturn(response("PAID"));

        mockMvc.perform(post("/api/v1/orders/{id}/sync", ORDER))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.order_number").value("ECO-000001"))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.payment.status").value("APPROVED"));
    }

    @Test
    void listsOnlyTheAuthenticatedCustomersOrders() throws Exception {
        when(users.requireCustomer()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.list(any(), anyInt(), anyInt())).thenReturn(List.of(response("PAID")));

        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$[0].order_number").value("ECO-000001"))
                .andExpect(jsonPath("$[0].fulfillments").isArray())
                .andExpect(jsonPath("$[0].impact_summary.factor_set_version").value("2026.1"));
        verify(users).requireCustomer();
    }

    @Test
    void getsTheCanonicalOrderForTheAuthenticatedCustomer() throws Exception {
        when(users.requireCustomer()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.get(any(), any())).thenReturn(response("PAID"));

        mockMvc.perform(get("/api/v1/orders/{id}", ORDER))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.order_number").value("ECO-000001"))
                .andExpect(jsonPath("$.payment.status").value("APPROVED"));
    }

    @Test
    void returnsAnEmptyArrayWhenTheCustomerHasNoOrders() throws Exception {
        when(users.requireCustomer()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.list(any(), anyInt(), anyInt())).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void rejectsNonIntegerPaginationAndMalformedOrderIdsAsBadRequests() throws Exception {
        mockMvc.perform(get("/api/v1/orders?page=invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));

        mockMvc.perform(get("/api/v1/orders/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    void hidesAnotherCustomersOrderAsNotFound() throws Exception {
        when(users.requireCustomer()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.get(any(), any())).thenThrow(new ApiException(
                ErrorCode.ORDER_NOT_FOUND, HttpStatus.NOT_FOUND, "No se encontró el pedido."));

        mockMvc.perform(get("/api/v1/orders/{id}", ORDER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void withoutASessionReturns401() throws Exception {
        when(users.requireCustomer()).thenThrow(
                new ApiException(ErrorCode.UNAUTHENTICATED, HttpStatus.UNAUTHORIZED, "Authentication is required."));

        mockMvc.perform(post("/api/v1/orders/{id}/sync", ORDER))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void exceedingTheRateLimitReturns429() throws Exception {
        when(users.requireCustomer()).thenReturn(new CurrentUser("auth|buyer", "buyer@example.invalid", true));
        when(service.sync(any(), any())).thenThrow(new ApiException(ErrorCode.RATE_LIMITED,
                HttpStatus.TOO_MANY_REQUESTS, "Se alcanzó el límite de verificaciones."));

        mockMvc.perform(post("/api/v1/orders/{id}/sync", ORDER))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }
}
