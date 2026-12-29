package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Política de resiliencia Backend → IA Core (ARCHITECTURE §18.1). Un servidor HTTP local sustituye al
 * IA Core para verificar, sin mocks, la traducción de cada respuesta al {@link EscalationReason}
 * técnico, el reintento único y la validación del contrato de éxito. Se ejecuta con el
 * {@code RestClient.Builder} y el {@code ObjectMapper} reales de la aplicación (snake_case).
 */
@SpringBootTest(properties = {
        "ecoshop.demo.country=MX",
        "ecoshop.demo.currency=MXN",
        "ecoshop.agent.internal-key=test-internal-key",
        "ecoshop.agent.attempt-timeout-seconds=1",
        "ecoshop.agent.total-budget-seconds=5"
})
@Testcontainers(disabledWithoutDocker = true)
class AiCoreClientIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private static HttpServer server;
    private static ExecutorService executor;
    private static final AtomicInteger requests = new AtomicInteger();
    private static volatile Consumer<HttpExchange> responder;

    @DynamicPropertySource
    static void aiCoreUrl(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newFixedThreadPool(4);
        server.setExecutor(executor);
        server.createContext("/api/v1/ai/chat", exchange -> {
            requests.incrementAndGet();
            try (var body = exchange.getRequestBody()) {
                body.readAllBytes();
            } catch (IOException ignored) {
                // La conexión puede cerrarse antes de leer el cuerpo.
            }
            try {
                responder.accept(exchange);
            } catch (RuntimeException ignored) {
                // El cliente puede cerrar la conexión tras un timeout.
            }
        });
        server.start();
        registry.add("ecoshop.agent.ai-core-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Autowired AiCoreClient client;

    @AfterEach
    void reset() {
        requests.set(0);
        responder = null;
    }

    @Test
    void validContractResponseIsAccepted() {
        UUID id = UUID.randomUUID();
        json(200, validBody(id, "faq_1"));

        AiCoreClient.Result result = client.chat(request(id));

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.response().intent()).isEqualTo(AgentIntent.FAQ);
        assertThat(requests.get()).isEqualTo(1);
    }

    @Test
    void serverErrorIsRetriedOnceThenReportsUnavailable() {
        json(503, "{}");

        AiCoreClient.Result result = client.chat(request(UUID.randomUUID()));

        assertThat(result.failure()).isEqualTo(EscalationReason.AI_UNAVAILABLE);
        assertThat(requests.get()).isEqualTo(2);
    }

    @Test
    void badGatewayIsRetriedThenReportsInvalidResponse() {
        json(502, "{}");

        AiCoreClient.Result result = client.chat(request(UUID.randomUUID()));

        assertThat(result.failure()).isEqualTo(EscalationReason.INVALID_AI_RESPONSE);
        assertThat(requests.get()).isEqualTo(2);
    }

    @Test
    void unauthorizedIsNotRetried() {
        json(401, "{}");

        AiCoreClient.Result result = client.chat(request(UUID.randomUUID()));

        assertThat(result.failure()).isEqualTo(EscalationReason.AI_UNAVAILABLE);
        assertThat(requests.get()).isEqualTo(1);
    }

    @Test
    void clientErrorIsInvalidResponseWithoutRetry() {
        json(400, "{}");

        AiCoreClient.Result result = client.chat(request(UUID.randomUUID()));

        assertThat(result.failure()).isEqualTo(EscalationReason.INVALID_AI_RESPONSE);
        assertThat(requests.get()).isEqualTo(1);
    }

    @Test
    void malformedJsonOn200IsInvalidResponse() {
        json(200, "{not-json");

        AiCoreClient.Result result = client.chat(request(UUID.randomUUID()));

        assertThat(result.failure()).isEqualTo(EscalationReason.INVALID_AI_RESPONSE);
    }

    @Test
    void responseForAnotherRequestIsRejected() {
        json(200, validBody(UUID.randomUUID(), "faq_1"));

        AiCoreClient.Result result = client.chat(request(UUID.randomUUID()));

        assertThat(result.failure()).isEqualTo(EscalationReason.INVALID_AI_RESPONSE);
    }

    @Test
    void timeoutIsReportedAsAiTimeout() {
        responder = exchange -> {
            try {
                Thread.sleep(3_000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        };

        AiCoreClient.Result result = client.chat(request(UUID.randomUUID()));

        assertThat(result.failure()).isEqualTo(EscalationReason.AI_TIMEOUT);
    }

    private static AiChatRequest request(UUID id) {
        return new AiChatRequest(id, "es", "MX", "¿Cuánto contamina una camiseta?",
                List.of(), List.of(new AiContextBlock("faq_1", ContextBlockType.FAQ, "FAQ", "texto", null)));
    }

    private static String validBody(UUID id, String... contextIds) {
        return "{\"request_id\":\"" + id + "\","
                + "\"answer\":\"Su huella es de 0.50 kg CO2e por unidad.\","
                + "\"intent\":\"FAQ\","
                + "\"confidence\":{\"intent\":0.9,\"grounding\":0.8,\"global\":0.8},"
                + "\"used_context_ids\":[\"" + String.join("\",\"", contextIds) + "\"],"
                + "\"escalation_reasons\":[]}";
    }

    private static void json(int status, String body) {
        responder = exchange -> {
            try {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } catch (IOException ex) {
                throw new RuntimeException(ex);
            }
        };
    }
}
