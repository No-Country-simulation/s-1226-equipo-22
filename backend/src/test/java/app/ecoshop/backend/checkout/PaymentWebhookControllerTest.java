package app.ecoshop.backend.checkout;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.error.GlobalExceptionHandler;
import app.ecoshop.backend.error.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PaymentWebhookController.class)
@Import({RequestIdFilter.class, GlobalExceptionHandler.class})
class PaymentWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentWebhookService service;

    @Test
    void acceptsProviderNotificationAndPassesTheSignedPaymentId() throws Exception {
        mockMvc.perform(post("/api/v1/webhooks/mercadopago")
                        .queryParam("country", "MX")
                        .queryParam("data.id", "123")
                        .header("x-request-id", "req-1")
                        .header("x-signature", "ts=1,v1=signed")
                        .contentType("application/json")
                        .content("{\"type\":\"payment\",\"data\":{\"id\":\"123\"}}"))
                .andExpect(status().isOk());

        verify(service).receive("MX", "123", "req-1", "ts=1,v1=signed", "payment");
    }

    @Test
    void usesTopicFallbackAndReturnsControlledUnauthorizedResponseWhenSignatureHeadersAreMissing() throws Exception {
        doThrow(new ApiException(ErrorCode.INVALID_WEBHOOK_SIGNATURE, HttpStatus.UNAUTHORIZED,
                "La firma de la notificación no es válida."))
                .when(service).receive("MX", "123", null, null, "payment");

        mockMvc.perform(post("/api/v1/webhooks/mercadopago")
                        .queryParam("country", "MX")
                        .queryParam("data.id", "123")
                        .queryParam("topic", "payment"))
                .andExpect(status().isUnauthorized());

        verify(service).receive("MX", "123", null, null, "payment");
    }

    @Test
    void returns401WhenSignatureVerificationFails() throws Exception {
        doThrow(new ApiException(ErrorCode.INVALID_WEBHOOK_SIGNATURE, HttpStatus.UNAUTHORIZED,
                "La firma de la notificación no es válida.")).when(service).receive(
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any());

        mockMvc.perform(post("/api/v1/webhooks/mercadopago")
                        .queryParam("country", "MX")
                        .queryParam("data.id", "123")
                        .header("x-request-id", "req-1")
                        .header("x-signature", "bad")
                        .contentType("application/json")
                        .content("{\"type\":\"payment\",\"data\":{\"id\":\"123\"}}"))
                .andExpect(status().isUnauthorized());
    }
}
