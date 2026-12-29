package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;

import app.ecoshop.backend.common.UuidV7;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Contrato HTTP real con gemini_main y un proveedor determinista. Ver README-ticket-17.md. */
@EnabledIfEnvironmentVariable(named = "GEMINI_CONTRACT_URL", matches = ".+")
@SpringBootTest(properties = {
        "ecoshop.demo.country=MX",
        "ecoshop.demo.currency=MXN",
        "ecoshop.agent.internal-key=contract-test",
        "ecoshop.agent.attempt-timeout-seconds=1",
        "ecoshop.agent.total-budget-seconds=5"
})
@Testcontainers
class GeminiHttpContractTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void coreUrl(DynamicPropertyRegistry registry) {
        registry.add("ecoshop.agent.ai-core-url", () -> System.getenv("GEMINI_CONTRACT_URL"));
    }

    @Autowired AiCoreClient client;

    private AiChatRequest request(String message) {
        return new AiChatRequest(UuidV7.generate(), "es", "MX", message, List.of(),
                List.of(new AiContextBlock("prd_1", ContextBlockType.PRODUCT_IMPACT,
                        "Botella", "Huella estimada de 0.29 kg CO2e.", null)));
    }

    @Test
    void acceptsGroundedResponseFromGeminiEntryPoint() {
        AiChatRequest request = request("¿Cuál es la huella?");
        AiCoreClient.Result result = client.chat(request);
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.response().requestId()).isEqualTo(request.requestId().toString());
        assertThat(result.response().intent()).isEqualTo(AgentIntent.PRODUCT_IMPACT);
        assertThat(result.response().usedContextIds()).containsExactly("prd_1");
        assertThat(result.response().confidence().global()).isEqualTo(0.85);
        assertThat(result.response().answer()).contains("0.29");
    }

    @Test
    void preservesHumanIntentWithoutContextOrReasons() {
        AiChatRequest request = new AiChatRequest(UuidV7.generate(), "es", "MX",
                "Quiero hablar con una persona", List.of(), List.of());
        AiCoreClient.Result result = client.chat(request);

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.response().intent()).isEqualTo(AgentIntent.HUMAN_HANDOFF);
        assertThat(result.response().escalationReasons()).isEmpty();
        assertThat(result.response().usedContextIds()).isEmpty();
    }

    @Test
    void invalidProviderOutputIsReported() {
        assertThat(client.chat(request("Salida inválida")).failure())
                .isEqualTo(EscalationReason.INVALID_AI_RESPONSE);
    }

    @Test
    void unavailableProviderIsReported() {
        assertThat(client.chat(request("Proveedor no disponible")).failure())
                .isEqualTo(EscalationReason.AI_UNAVAILABLE);
    }

    @Test
    void timeoutIsReported() {
        assertThat(client.chat(request("Respuesta lenta")).failure())
                .isEqualTo(EscalationReason.AI_TIMEOUT);
    }
}
