package app.ecoshop.backend.agent;

import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Puerta Backend del agente de IA (ARCHITECTURE §4.2, §6.3, §8.1, §18.1). Es el único punto que
 * habla con el IA Core: valida Turnstile o la sesión firmada, aplica los límites de uso, redacta
 * PII, construye el contexto y decide el estado final del chat. El navegador nunca conoce la URL ni
 * la clave interna del IA Core.
 *
 * <p>Regla de estado (§8.1): fallo técnico → {@code FALLBACK}; intención HUMAN_HANDOFF o algún
 * motivo semántico → {@code NEEDS_HUMAN}; en otro caso → {@code ANSWERED}. El {@code handoff} es derivado:
 * {@code status != ANSWERED}.
 */
@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    private static final String LOCALE = "es";
    private static final int MAX_HISTORY_TURNS = 6;
    private static final int MAX_TURN_LENGTH = 500;
    private static final int MAX_MESSAGE_LENGTH = 500;
    private static final int MAX_CONTEXT_BLOCKS = 8;
    private static final String FALLBACK_LEAD =
            "Ahora mismo no puedo responder con el asistente. Esto es lo más cercano que encontré: ";
    private static final String FALLBACK_HANDOFF =
            "Ahora mismo no puedo responder con el asistente. Puedes escribir a nuestro canal de "
                    + "atención para que te ayude una persona.";

    private final DemoProperties demo;
    private final AgentSessionToken sessions;
    private final TurnstileVerifier turnstile;
    private final AgentRateLimiter rateLimiter;
    private final PiiRedactor redactor;
    private final AgentContextRepository context;
    private final AiCoreClient aiCore;
    private final KgCo2eValidator figures;
    private final AgentInteractionRepository interactions;

    public AgentService(DemoProperties demo,
                        AgentSessionToken sessions,
                        TurnstileVerifier turnstile,
                        AgentRateLimiter rateLimiter,
                        PiiRedactor redactor,
                        AgentContextRepository context,
                        AiCoreClient aiCore,
                        KgCo2eValidator figures,
                        AgentInteractionRepository interactions) {
        this.demo = demo;
        this.sessions = sessions;
        this.turnstile = turnstile;
        this.rateLimiter = rateLimiter;
        this.redactor = redactor;
        this.context = context;
        this.aiCore = aiCore;
        this.figures = figures;
        this.interactions = interactions;
    }

    /** Procesa un mensaje del chat y devuelve la respuesta pública del contrato §6.3. */
    public ChatResponse chat(ChatRequest request, String clientIp) {
        long startedAt = System.nanoTime();

        String country = country(request.country());

        // Control previo por IP (ARCHITECTURE §18.1): se aplica antes de Turnstile para que una IP que
        // supera el límite reciba 429 sin provocar llamadas repetidas a siteverify con tokens inválidos.
        AgentRateLimiter.Decision ipLimit = rateLimiter.checkIp(clientIp);
        if (ipLimit.kind() == AgentRateLimiter.Decision.Kind.IP_LIMITED) {
            throw rateLimited(ipLimit);
        }

        String sessionId = authenticate(request, clientIp);
        String sessionToken = sessions.issue(sessionId);

        AgentRateLimiter.Decision limit = rateLimiter.checkSessionAndDaily(sessionId);
        if (limit.kind() == AgentRateLimiter.Decision.Kind.SESSION_LIMITED) {
            throw rateLimited(limit);
        }

        PiiRedactor.Result message = redactor.redact(request.message());
        NormalizedHistory history = normalizeHistory(request.history());
        List<AiContextBlock> blocks = context(country, request.productId(), message.text());

        AiChatResponse answer = null;
        EscalationReason failure = null;
        if (message.blocked() || history.blocked()) {
            // Política de datos: hay sensibilidad que el filtro local no puede redactar con seguridad.
            log.info("Mensaje bloqueado por política de datos; no se envía al IA Core");
            failure = EscalationReason.AI_UNAVAILABLE;
        } else if (limit.kind() == AgentRateLimiter.Decision.Kind.DAILY_REACHED) {
            log.warn("Tope diario del agente alcanzado; se responde con el fallback");
            failure = EscalationReason.AI_UNAVAILABLE;
        } else {
            AiChatRequest aiRequest = new AiChatRequest(
                    UuidV7.generate(), LOCALE, country, truncate(message.text(), MAX_MESSAGE_LENGTH),
                    history.turns(), blocks);
            AiCoreClient.Result result = aiCore.chat(aiRequest);
            if (result.isSuccess() && figures.isGrounded(result.response().answer(), blocks)) {
                answer = result.response();
            } else if (result.isSuccess()) {
                log.error("La respuesta del IA Core cita cifras no respaldadas por el contexto");
                failure = EscalationReason.INVALID_AI_RESPONSE;
            } else {
                failure = result.failure();
            }
        }

        ChatStatus status;
        AgentIntent intent = null;
        Confidence confidence = null;
        List<EscalationReason> reasons;
        List<ChatResponse.Source> sources;
        String answerText;
        if (answer != null) {
            intent = answer.intent();
            confidence = answer.confidence();
            reasons = answer.escalationReasons();
            status = intent == AgentIntent.HUMAN_HANDOFF || !reasons.isEmpty()
                    ? ChatStatus.NEEDS_HUMAN : ChatStatus.ANSWERED;
            sources = sources(answer.usedContextIds(), blocks);
            answerText = answer.answer();
        } else {
            status = ChatStatus.FALLBACK;
            reasons = List.of(failure);
            AiContextBlock best = firstFaq(blocks);
            sources = best == null ? List.of()
                    : List.of(new ChatResponse.Source(best.type(), best.id(), best.title()));
            answerText = best == null ? FALLBACK_HANDOFF : FALLBACK_LEAD + best.text();
        }

        int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
        interactions.record(new AgentInteractionRepository.Interaction(
                country, intent, confidence == null ? null : confidence.global(), status, reasons,
                latencyMs, message.text()));

        return new ChatResponse(sessionToken, status, answerText, intent, confidence, reasons,
                new ChatResponse.Handoff(status != ChatStatus.ANSWERED), sources);
    }

    /** Resuelve la sesión: sesión firmada vigente o, en el primer mensaje, Turnstile. */
    private String authenticate(ChatRequest request, String clientIp) {
        if (request.sessionToken() != null && !request.sessionToken().isBlank()) {
            return sessions.verify(request.sessionToken()).orElseThrow(AgentService::captchaFailed);
        }
        if (!turnstile.verify(request.turnstileToken(), clientIp)) {
            throw captchaFailed();
        }
        return UuidV7.generate().toString();
    }

    /** Trata el historial del navegador como entrada no confiable: acota, redacta, descarta y recorta. */
    private NormalizedHistory normalizeHistory(List<HistoryTurn> raw) {
        if (raw == null) {
            return new NormalizedHistory(List.of(), false);
        }
        // Se acota la entrada antes de redactar: el endpoint es público y no debe procesar una lista
        // arbitrariamente grande solo para quedarse con los últimos turnos (ARCHITECTURE §18.1).
        List<HistoryTurn> input = raw.size() > MAX_HISTORY_TURNS
                ? raw.subList(raw.size() - MAX_HISTORY_TURNS, raw.size())
                : raw;
        List<HistoryTurn> turns = new ArrayList<>();
        boolean blocked = false;
        for (HistoryTurn turn : input) {
            if (turn == null || turn.role() == null || turn.text() == null || turn.text().isBlank()) {
                continue;
            }
            PiiRedactor.Result redacted = redactor.redact(turn.text());
            blocked |= redacted.blocked();
            turns.add(new HistoryTurn(turn.role(), truncate(redacted.text(), MAX_TURN_LENGTH)));
        }
        return new NormalizedHistory(List.copyOf(turns), blocked);
    }

    /** Contexto público de la tienda: FAQ publicadas y, si hay ficha, impacto y alternativas. */
    private List<AiContextBlock> context(String country, UUID productId, String query) {
        List<AiContextBlock> blocks = new ArrayList<>(context.faq(query, country));
        if (productId != null) {
            context.productImpact(productId, country).ifPresent(blocks::add);
            blocks.addAll(context.alternatives(productId, country));
        }
        return blocks.size() > MAX_CONTEXT_BLOCKS ? List.copyOf(blocks.subList(0, MAX_CONTEXT_BLOCKS)) : blocks;
    }

    private static List<ChatResponse.Source> sources(List<String> ids, List<AiContextBlock> blocks) {
        List<ChatResponse.Source> sources = new ArrayList<>();
        for (String id : ids) {
            blocks.stream().filter(block -> block.id().equals(id)).findFirst()
                    .ifPresent(block -> sources.add(
                            new ChatResponse.Source(block.type(), block.id(), block.title())));
        }
        return sources;
    }

    private static AiContextBlock firstFaq(List<AiContextBlock> blocks) {
        return blocks.stream().filter(block -> block.type() == ContextBlockType.FAQ).findFirst().orElse(null);
    }

    private String country(String requested) {
        if (requested == null || requested.isBlank()) {
            return demo.country();
        }
        if (!requested.equals(demo.country())) {
            throw new AgentFailure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.COUNTRY_NOT_ENABLED.name(),
                    "El país no está habilitado para la demo.");
        }
        return requested;
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max);
    }

    private static AgentFailure captchaFailed() {
        return new AgentFailure(HttpStatus.FORBIDDEN, ErrorCode.CAPTCHA_FAILED.name(),
                "No se pudo verificar el captcha. Vuelve a intentarlo.");
    }

    private static AgentFailure rateLimited(AgentRateLimiter.Decision limit) {
        return new AgentFailure(HttpStatus.TOO_MANY_REQUESTS, ErrorCode.RATE_LIMITED.name(),
                "Se superó el límite de mensajes. Inténtalo más tarde.", (int) limit.retryAfterSeconds());
    }

    /** Historial ya redactado y recortado, junto con la marca de sensibilidad no redactable. */
    private record NormalizedHistory(List<HistoryTurn> turns, boolean blocked) {}
}
