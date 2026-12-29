package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.config.DemoProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Orquestación de la puerta del agente (ARCHITECTURE §4.2, §6.3, §8.1, §18.1). */
class AgentServiceTest {

    private static final AiContextBlock FAQ = new AiContextBlock(
            "faq_1", ContextBlockType.FAQ, "¿Cómo calculan la huella?",
            "La huella estimada es de 0.50 kg CO2e por unidad.", null);

    private AgentSessionToken sessions;
    private TurnstileVerifier turnstile;
    private AgentRateLimiter rateLimiter;
    private AgentContextRepository context;
    private AiCoreClient aiCore;
    private AgentInteractionRepository interactions;
    private AgentService service;

    @BeforeEach
    void setUp() {
        sessions = mock(AgentSessionToken.class);
        turnstile = mock(TurnstileVerifier.class);
        rateLimiter = mock(AgentRateLimiter.class);
        context = mock(AgentContextRepository.class);
        aiCore = mock(AiCoreClient.class);
        interactions = mock(AgentInteractionRepository.class);
        service = new AgentService(new DemoProperties("MX", "MXN"), sessions, turnstile, rateLimiter,
                new PiiRedactor(), context, aiCore, new KgCo2eValidator(), interactions);
        when(sessions.verify("session-token")).thenReturn(Optional.of("session-1"));
        when(sessions.issue(anyString())).thenReturn("renewed-token");
        when(rateLimiter.checkIp(anyString()))
                .thenReturn(new AgentRateLimiter.Decision(AgentRateLimiter.Decision.Kind.ALLOWED, 0));
        when(rateLimiter.checkSessionAndDaily(anyString()))
                .thenReturn(new AgentRateLimiter.Decision(AgentRateLimiter.Decision.Kind.ALLOWED, 0));
        when(context.faq(anyString(), anyString())).thenReturn(List.of(FAQ));
    }

    @Test
    void answeredReplyIsReturnedWithDerivedSourcesAndNoHandoff() {
        when(aiCore.chat(any())).thenReturn(success(new AiChatResponse(
                "ignored", "La huella estimada es de 0.50 kg CO2e por unidad.", AgentIntent.FAQ,
                new Confidence(0.9, 0.9, 0.9), List.of("faq_1"), List.of())));

        ChatResponse response = service.chat(message("¿Cómo se calcula la huella?"), "203.0.113.7");

        assertThat(response.sessionToken()).isEqualTo("renewed-token");
        assertThat(response.status()).isEqualTo(ChatStatus.ANSWERED);
        assertThat(response.intent()).isEqualTo(AgentIntent.FAQ);
        assertThat(response.confidence()).isEqualTo(new Confidence(0.9, 0.9, 0.9));
        assertThat(response.handoff().offered()).isFalse();
        assertThat(response.sources()).extracting(ChatResponse.Source::id).containsExactly("faq_1");
        verify(interactions).record(any());
    }

    @Test
    void semanticEscalationProducesNeedsHuman() {
        when(aiCore.chat(any())).thenReturn(success(new AiChatResponse(
                "ignored", "No estoy seguro de poder responder esto.", AgentIntent.FAQ,
                new Confidence(0.4, 0.3, 0.3), List.of("faq_1"), List.of(EscalationReason.LOW_CONFIDENCE))));

        ChatResponse response = service.chat(message("hola"), "203.0.113.7");

        assertThat(response.status()).isEqualTo(ChatStatus.NEEDS_HUMAN);
        assertThat(response.handoff().offered()).isTrue();
        assertThat(response.escalationReasons()).containsExactly(EscalationReason.LOW_CONFIDENCE);
    }

    @Test
    void humanIntentOffersHandoffInPublicContractWithoutReasons() throws Exception {
        when(context.faq(anyString(), anyString())).thenReturn(List.of());
        when(aiCore.chat(any())).thenReturn(success(new AiChatResponse(
                "ignored", "Has solicitado atención humana.", AgentIntent.HUMAN_HANDOFF,
                new Confidence(0.9, 0.9, 0.9), List.of(), List.of())));

        MockMvcBuilders.standaloneSetup(new AgentChatController(service)).build()
                .perform(post("/api/v1/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionToken\":\"session-token\",\"country\":\"MX\","
                                + "\"message\":\"Quiero hablar con una persona\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEEDS_HUMAN"))
                .andExpect(jsonPath("$.intent").value("HUMAN_HANDOFF"))
                .andExpect(jsonPath("$.handoff.offered").value(true));
    }

    @Test
    void technicalFailureProducesFallbackWithTheBestFaq() {
        when(aiCore.chat(any())).thenReturn(new AiCoreClient.Result(null, EscalationReason.AI_TIMEOUT));

        ChatResponse response = service.chat(message("hola"), "203.0.113.7");

        assertThat(response.status()).isEqualTo(ChatStatus.FALLBACK);
        assertThat(response.intent()).isNull();
        assertThat(response.confidence()).isNull();
        assertThat(response.escalationReasons()).containsExactly(EscalationReason.AI_TIMEOUT);
        assertThat(response.answer()).startsWith("Ahora mismo no puedo responder").contains(FAQ.text());
        assertThat(response.handoff().offered()).isTrue();
        assertThat(response.sources()).extracting(ChatResponse.Source::id).containsExactly("faq_1");
    }

    @Test
    void fallbackWithoutContextOffersAHumanHandoff() {
        when(context.faq(anyString(), anyString())).thenReturn(List.of());
        when(aiCore.chat(any())).thenReturn(new AiCoreClient.Result(null, EscalationReason.AI_UNAVAILABLE));

        ChatResponse response = service.chat(message("hola"), "203.0.113.7");

        assertThat(response.status()).isEqualTo(ChatStatus.FALLBACK);
        assertThat(response.sources()).isEmpty();
        assertThat(response.answer()).contains("persona");
    }

    @Test
    void ungroundedFiguresAreDiscardedAsInvalidAiResponse() {
        when(aiCore.chat(any())).thenReturn(success(new AiChatResponse(
                "ignored", "Su huella es de 9.99 kg CO2e por unidad.", AgentIntent.PRODUCT_IMPACT,
                new Confidence(0.9, 0.9, 0.9), List.of(), List.of())));

        ChatResponse response = service.chat(message("¿Cuánto contamina?"), "203.0.113.7");

        assertThat(response.status()).isEqualTo(ChatStatus.FALLBACK);
        assertThat(response.escalationReasons()).containsExactly(EscalationReason.INVALID_AI_RESPONSE);
    }

    @Test
    void sessionRateLimitReturnsTooManyRequests() {
        when(rateLimiter.checkSessionAndDaily(anyString())).thenReturn(
                new AgentRateLimiter.Decision(AgentRateLimiter.Decision.Kind.SESSION_LIMITED, 1200));

        AgentFailure failure = failFrom(() -> service.chat(message("hola"), "203.0.113.7"));

        assertThat(failure.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(failure.code()).isEqualTo("RATE_LIMITED");
        assertThat(failure.retryAfterSeconds()).isEqualTo(1200);
        verifyNoInteractions(aiCore);
    }

    @Test
    void dailyCapFallsBackWithoutCallingTheAiCore() {
        when(rateLimiter.checkSessionAndDaily(anyString())).thenReturn(
                new AgentRateLimiter.Decision(AgentRateLimiter.Decision.Kind.DAILY_REACHED, 3600));

        ChatResponse response = service.chat(message("hola"), "203.0.113.7");

        assertThat(response.status()).isEqualTo(ChatStatus.FALLBACK);
        assertThat(response.escalationReasons()).containsExactly(EscalationReason.AI_UNAVAILABLE);
        verify(aiCore, never()).chat(any());
    }

    @Test
    void missingCaptchaOnTheFirstMessageIsRejected() {
        when(turnstile.verify("turnstile-token", "203.0.113.7")).thenReturn(false);

        AgentFailure failure = failFrom(() -> service.chat(
                new ChatRequest(null, "turnstile-token", "MX", "hola", null, null), "203.0.113.7"));

        assertThat(failure.status()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(failure.code()).isEqualTo("CAPTCHA_FAILED");
        verifyNoInteractions(aiCore);
    }

    @Test
    void disabledCountryIsRejected() {
        AgentFailure failure = failFrom(() -> service.chat(
                new ChatRequest("session-token", null, "AR", "hola", null, null), "203.0.113.7"));

        assertThat(failure.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(failure.code()).isEqualTo("COUNTRY_NOT_ENABLED");
    }

    @Test
    void unredactableSensitiveMessageNeverReachesTheAiCore() {
        ChatResponse response = service.chat(message("mi clabe es 032180000118359719"), "203.0.113.7");

        assertThat(response.status()).isEqualTo(ChatStatus.FALLBACK);
        assertThat(response.escalationReasons()).containsExactly(EscalationReason.AI_UNAVAILABLE);
        verify(aiCore, never()).chat(any());
    }

    @Test
    void blockedMessageIsPersistedWithoutTheSensitiveValue() {
        ChatResponse response = service.chat(message("mi cvv es 123"), "203.0.113.7");

        assertThat(response.status()).isEqualTo(ChatStatus.FALLBACK);
        ArgumentCaptor<AgentInteractionRepository.Interaction> captured =
                ArgumentCaptor.forClass(AgentInteractionRepository.Interaction.class);
        verify(interactions).record(captured.capture());
        assertThat(captured.getValue().messageRedacted()).doesNotContain("123");
        verify(aiCore, never()).chat(any());
    }

    @Test
    void oversizedHistoryIsTrimmedToTheLastTurnsBeforeProcessing() {
        when(aiCore.chat(any())).thenReturn(success(new AiChatResponse(
                "ignored", "Hola.", AgentIntent.FAQ, new Confidence(0.9, 0.9, 0.9), List.of(), List.of())));

        List<HistoryTurn> history = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            history.add(new HistoryTurn(HistoryRole.USER, "turno " + i));
        }

        service.chat(new ChatRequest("session-token", null, "MX", "hola", history, null), "203.0.113.7");

        ArgumentCaptor<AiChatRequest> captured = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiCore).chat(captured.capture());
        assertThat(captured.getValue().history()).extracting(HistoryTurn::text).containsExactly(
                "turno 44", "turno 45", "turno 46", "turno 47", "turno 48", "turno 49");
    }

    @Test
    void persistenceFailureIsNotSwallowed() {
        when(aiCore.chat(any())).thenReturn(success(new AiChatResponse(
                "ignored", "Hola.", AgentIntent.FAQ, new Confidence(0.9, 0.9, 0.9), List.of(), List.of())));
        doThrow(new DataAccessResourceFailureException("db")).when(interactions).record(any());

        assertThatThrownBy(() -> service.chat(message("hola"), "203.0.113.7"))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }

    private static ChatRequest message(String text) {
        return new ChatRequest("session-token", null, "MX", text, null, null);
    }

    private static AiCoreClient.Result success(AiChatResponse response) {
        return new AiCoreClient.Result(response, null);
    }

    private static AgentFailure failFrom(ThrowingCallable callable) {
        return (AgentFailure) catchThrowable(callable);
    }
}
