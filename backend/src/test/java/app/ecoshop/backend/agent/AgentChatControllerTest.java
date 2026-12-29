package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.error.GlobalExceptionHandler;
import app.ecoshop.backend.error.RequestIdFilter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Contrato público {@code POST /api/v1/agent/chat} y sobre de error (ARCHITECTURE §6.3, §22). */
@WebMvcTest(controllers = AgentChatController.class)
@Import({RequestIdFilter.class, GlobalExceptionHandler.class, AgentErrorHandler.class})
class AgentChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AgentService service;

    @Test
    void returnsThePublicChatContract() throws Exception {
        when(service.chat(any(), anyString())).thenReturn(new ChatResponse(
                "session-token", ChatStatus.ANSWERED, "La huella se calcula con factores oficiales.",
                AgentIntent.FAQ, new Confidence(0.9, 0.9, 0.9), List.of(),
                new ChatResponse.Handoff(false),
                List.of(new ChatResponse.Source(ContextBlockType.FAQ, "faq_1", "¿Cómo se calcula?"))));

        mockMvc.perform(post("/api/v1/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\"}"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.session_token").value("session-token"))
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.intent").value("FAQ"))
                .andExpect(jsonPath("$.confidence.global").value(0.9))
                .andExpect(jsonPath("$.escalation_reasons").isArray())
                .andExpect(jsonPath("$.handoff.offered").value(false))
                .andExpect(jsonPath("$.sources[0].id").value("faq_1"))
                .andExpect(jsonPath("$.sources[0].type").value("FAQ"));
    }

    @Test
    void blankMessageIsRejectedByTheCommonEnvelope() throws Exception {
        mockMvc.perform(post("/api/v1/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.error.request_id").exists());
    }

    @Test
    void captchaFailureUsesTheErrorEnvelope() throws Exception {
        when(service.chat(any(), anyString())).thenThrow(new AgentFailure(
                HttpStatus.FORBIDDEN, "CAPTCHA_FAILED", "No se pudo verificar el captcha."));

        mockMvc.perform(post("/api/v1/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\",\"turnstile_token\":\"bad\"}"))
                .andExpect(status().isForbidden())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.error.code").value("CAPTCHA_FAILED"))
                .andExpect(jsonPath("$.error.request_id").exists());
    }

    @Test
    void rateLimitedAddsRetryAfter() throws Exception {
        when(service.chat(any(), anyString())).thenThrow(new AgentFailure(
                HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Se superó el límite de mensajes.", 1800));

        mockMvc.perform(post("/api/v1/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\",\"session_token\":\"token\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "1800"))
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void resolvesTheClientIpFromTheLastForwardedEntry() throws Exception {
        when(service.chat(any(), anyString())).thenReturn(new ChatResponse(
                "token", ChatStatus.FALLBACK, "respuesta", null, null,
                List.of(EscalationReason.AI_UNAVAILABLE), new ChatResponse.Handoff(true), List.of()));

        mockMvc.perform(post("/api/v1/agent/chat")
                        .header("X-Forwarded-For", "203.0.113.7, 10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<String> ip = ArgumentCaptor.forClass(String.class);
        verify(service).chat(any(), ip.capture());
        assertThat(ip.getValue()).isEqualTo("10.0.0.1");
    }

    @Test
    void aSpoofedForwardedEntryIsNotTrusted() throws Exception {
        when(service.chat(any(), anyString())).thenReturn(new ChatResponse(
                "token", ChatStatus.FALLBACK, "respuesta", null, null,
                List.of(EscalationReason.AI_UNAVAILABLE), new ChatResponse.Handoff(true), List.of()));

        mockMvc.perform(post("/api/v1/agent/chat")
                        .header("X-Forwarded-For", "1.2.3.4, 198.51.100.7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<String> ip = ArgumentCaptor.forClass(String.class);
        verify(service).chat(any(), ip.capture());
        assertThat(ip.getValue()).isEqualTo("198.51.100.7");
    }

    @Test
    void oversizedHistoryIsRejectedByTheCommonEnvelope() throws Exception {
        StringBuilder history = new StringBuilder("[");
        for (int i = 0; i < ChatRequest.MAX_HISTORY_ENTRIES + 1; i++) {
            if (i > 0) {
                history.append(',');
            }
            history.append("{\"role\":\"user\",\"text\":\"turno ").append(i).append("\"}");
        }
        history.append(']');

        mockMvc.perform(post("/api/v1/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\",\"history\":" + history + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }
}
