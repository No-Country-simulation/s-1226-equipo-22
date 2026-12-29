package app.ecoshop.backend.agent;

import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Cliente Backend → IA Core para {@code POST /api/v1/ai/chat} (ARCHITECTURE §5, §18.1). El navegador
 * nunca llama al IA Core: solo el Backend conoce la URL y la cabecera {@code X-Internal-Key}.
 *
 * <p>Política de resiliencia: timeout de 8 segundos por intento y presupuesto total de 18 segundos con
 * un único reintento inmediato, solo para timeout, fallo de conexión y respuestas 5xx. La tabla de
 * resultados de §18.1 se traduce a un {@link EscalationReason} técnico; una respuesta HTTP 200 se
 * valida contra el contrato antes de aceptarse.
 */
@Component
public class AiCoreClient {

    private static final Logger log = LoggerFactory.getLogger(AiCoreClient.class);
    private static final String CHAT_PATH = "/api/v1/ai/chat";
    private static final String INTERNAL_KEY_HEADER = "X-Internal-Key";
    private static final Pattern UNUSABLE_ANSWER = Pattern.compile(
            "<[^>]+>|(?:https?|ftp)://|www\\.|\\[[^\\]]+\\]\\([^)]*\\)", Pattern.CASE_INSENSITIVE);

    private final AgentProperties properties;
    private final RestClient client;

    public AiCoreClient(AgentProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        int timeoutSeconds = Math.max(1, properties.getAttemptTimeoutSeconds());
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        this.client = builder.requestFactory(factory).build();
    }

    /**
     * Resultado del envío: {@code response} cuando el IA Core respondió conforme al contrato, o
     * {@code failure} con el motivo técnico determinado por el último intento.
     */
    public record Result(AiChatResponse response, EscalationReason failure) {

        public boolean isSuccess() {
            return response != null;
        }
    }

    /** Envía la petición normalizada aplicando la política de reintento y el presupuesto total. */
    public Result chat(AiChatRequest request) {
        Duration budget = Duration.ofSeconds(Math.max(1, properties.getTotalBudgetSeconds()));
        Duration attemptTimeout = Duration.ofSeconds(Math.max(1, properties.getAttemptTimeoutSeconds()));
        Instant deadline = Instant.now().plus(budget);

        Outcome outcome = attempt(request);
        if (outcome.response() == null && outcome.retryable()
                && Instant.now().plus(attemptTimeout).isBefore(deadline)) {
            log.info("Reintento Backend → IA Core tras fallo {}", outcome.failure());
            outcome = attempt(request);
        }
        return new Result(outcome.response(), outcome.failure());
    }

    private record Outcome(AiChatResponse response, EscalationReason failure, boolean retryable) {

        static Outcome success(AiChatResponse response) {
            return new Outcome(response, null, false);
        }

        static Outcome failure(EscalationReason failure, boolean retryable) {
            return new Outcome(null, failure, retryable);
        }
    }

    private Outcome attempt(AiChatRequest request) {
        if (properties.getAiCoreUrl().isBlank()) {
            log.error("El IA Core no está configurado; se responde con el fallback del agente");
            return Outcome.failure(EscalationReason.AI_UNAVAILABLE, false);
        }
        try {
            ResponseEntity<AiChatResponse> entity = client.post()
                    .uri(chatUrl())
                    .header(INTERNAL_KEY_HEADER, properties.getInternalKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toEntity(AiChatResponse.class);
            if (entity.getStatusCode().value() != 200) {
                log.error("El IA Core respondió {} en lugar de 200", entity.getStatusCode().value());
                return Outcome.failure(EscalationReason.INVALID_AI_RESPONSE, false);
            }
            AiChatResponse body = entity.getBody();
            if (body == null || !isContractValid(body, request)) {
                log.error("El IA Core devolvió una respuesta fuera del contrato");
                return Outcome.failure(EscalationReason.INVALID_AI_RESPONSE, false);
            }
            return Outcome.success(body);
        } catch (HttpClientErrorException ex) {
            int status = ex.getStatusCode().value();
            if (status == 401) {
                log.error("La clave interna del IA Core es inválida (401)");
                return Outcome.failure(EscalationReason.AI_UNAVAILABLE, false);
            }
            log.error("El IA Core respondió {}: {}", status, ex.getResponseBodyAsString());
            return Outcome.failure(EscalationReason.INVALID_AI_RESPONSE, false);
        } catch (HttpServerErrorException ex) {
            int status = ex.getStatusCode().value();
            log.error("El IA Core respondió {}: {}", status, ex.getResponseBodyAsString());
            return status == 502
                    ? Outcome.failure(EscalationReason.INVALID_AI_RESPONSE, true)
                    : Outcome.failure(EscalationReason.AI_UNAVAILABLE, true);
        } catch (ResourceAccessException ex) {
            // Timeout o fallo de conexión; ambos se reintentan mientras quede presupuesto.
            if (isTimeout(ex)) {
                log.error("Timeout al llamar al IA Core");
                return Outcome.failure(EscalationReason.AI_TIMEOUT, true);
            }
            log.error("Fallo de conexión con el IA Core: {}", ex.getMessage());
            return Outcome.failure(EscalationReason.AI_UNAVAILABLE, true);
        } catch (HttpMessageConversionException ex) {
            // JSON malformado o esquema inválido en un 200: no se reintenta.
            log.error("El IA Core devolvió un cuerpo ininteligible: {}", ex.getClass().getSimpleName());
            return Outcome.failure(EscalationReason.INVALID_AI_RESPONSE, false);
        } catch (RestClientException ex) {
            log.error("Respuesta ininteligible del IA Core: {}", ex.getClass().getSimpleName());
            return Outcome.failure(EscalationReason.INVALID_AI_RESPONSE, false);
        }
    }

    private String chatUrl() {
        String base = properties.getAiCoreUrl();
        return (base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + CHAT_PATH;
    }

    /** Valida el contrato de la respuesta de éxito (ARCHITECTURE §5.1) antes de aceptarla. */
    private static boolean isContractValid(AiChatResponse body, AiChatRequest request) {
        if (body.requestId() == null || !body.requestId().equals(request.requestId().toString())) {
            return false;
        }
        String answer = body.answer();
        if (answer == null || answer.isBlank() || answer.length() > 1200
                || UNUSABLE_ANSWER.matcher(answer).find()) {
            return false;
        }
        if (body.intent() == null || body.confidence() == null || body.usedContextIds() == null
                || body.escalationReasons() == null) {
            return false;
        }
        Confidence confidence = body.confidence();
        if (!inUnitRange(confidence.intent()) || !inUnitRange(confidence.grounding())
                || !inUnitRange(confidence.global())) {
            return false;
        }
        if (Math.abs(confidence.global() - Math.min(confidence.intent(), confidence.grounding())) > 1e-9) {
            return false;
        }
        Set<String> allowedIds = new HashSet<>();
        for (AiContextBlock block : request.contextBlocks()) {
            allowedIds.add(block.id());
        }
        if (!allowedIds.containsAll(body.usedContextIds())) {
            return false;
        }
        List<EscalationReason> semantic = List.of(
                EscalationReason.LOW_CONFIDENCE, EscalationReason.NO_CONTEXT_FOUND, EscalationReason.OUT_OF_SCOPE);
        return semantic.containsAll(body.escalationReasons());
    }

    private static boolean inUnitRange(double value) {
        return value >= 0 && value <= 1;
    }

    private static boolean isTimeout(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
