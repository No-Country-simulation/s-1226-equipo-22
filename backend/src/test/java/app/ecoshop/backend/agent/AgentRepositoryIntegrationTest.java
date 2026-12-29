package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Persistencia y contexto del agente sobre el esquema real (ARCHITECTURE §9.8, §15.6, §15.8, §18.1).
 */
@SpringBootTest(properties = {
        "ecoshop.demo.country=MX",
        "ecoshop.demo.currency=MXN",
        "ecoshop.agent.session-hourly-limit=2",
        "ecoshop.agent.ip-hourly-limit=2",
        "ecoshop.agent.daily-limit=2"
})
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class AgentRepositoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate jdbc;
    @Autowired AgentContextRepository context;
    @Autowired AgentInteractionRepository interactions;
    @Autowired AgentRateLimiter rateLimiter;

    private UUID product;
    private UUID alternative;

    @BeforeEach
    void seed() {
        UUID brand = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        product = UUID.randomUUID();
        alternative = UUID.randomUUID();
        UUID sku = UUID.randomUUID();
        UUID altSku = UUID.randomUUID();
        jdbc.update("INSERT INTO brands(id,slug,name,status) VALUES (?, 'agent-brand', 'Marca', 'ACTIVE')", brand);
        jdbc.update("INSERT INTO categories(id,slug,name) VALUES (?, 'agent-category', 'Categoría')", category);
        jdbc.update("INSERT INTO products(id,brand_id,category_id,slug,name,status,origin_country,transport_mode) "
                + "VALUES (?, ?, ?, 'agent-product', 'Camiseta de algodón', 'ACTIVE', 'MX', 'ROAD')",
                product, brand, category);
        jdbc.update("INSERT INTO products(id,brand_id,category_id,slug,name,status,origin_country,transport_mode) "
                + "VALUES (?, ?, ?, 'agent-alternative', 'Camiseta reciclada', 'ACTIVE', 'MX', 'ROAD')",
                alternative, brand, category);
        jdbc.update("INSERT INTO product_skus(id,product_id,sku_code,stock_on_hand,stock_reserved) "
                + "VALUES (?, ?, 'AGENT-1', 10, 1), (?, ?, 'AGENT-2', 10, 1)", sku, product, altSku, alternative);
        jdbc.update("INSERT INTO product_prices(id,sku_id,country,currency,amount) "
                + "VALUES (?, ?, 'MX', 'MXN', 300), (?, ?, 'MX', 'MXN', 320)",
                UUID.randomUUID(), sku, UUID.randomUUID(), altSku);
        jdbc.update("INSERT INTO emission_factor_sets(id,version,status) VALUES (?, 'agent-set', 'ACTIVE')",
                UUID.randomUUID());
        jdbc.update("INSERT INTO product_impact(id,product_id,country,footprint_kg_co2e,kg_materials,kg_packaging,"
                + "kg_transport,quality,level,baseline_kg_co2e,factor_set_version,computed_at) "
                + "VALUES (?, ?, 'MX', 0.500, 0.4, 0.05, 0.05, 'ESTIMATED', 'MEDIUM_IMPACT', 0.6, 'agent-set', now()), "
                + "(?, ?, 'MX', 0.250, 0.2, 0.025, 0.025, 'ESTIMATED', 'LOW_IMPACT', 0.6, 'agent-set', now())",
                UUID.randomUUID(), product, UUID.randomUUID(), alternative);
        jdbc.update("INSERT INTO faq_entries(id,question,answer,published,country_scope) "
                + "VALUES (?, '¿Cómo calculan la huella de carbono?', "
                + "'La huella se calcula con factores de emisión oficiales.', true, 'MX')", UUID.randomUUID());
    }

    @Test
    void faqSearchReturnsPublishedEntriesForTheEnabledCountry() {
        List<AiContextBlock> blocks = context.faq("huella de carbono", "MX");

        assertThat(blocks).isNotEmpty();
        assertThat(blocks.getFirst().type()).isEqualTo(ContextBlockType.FAQ);
        assertThat(blocks.getFirst().id()).startsWith("faq_");
        assertThat(context.faq("huella de carbono", "AR")).isEmpty();
        assertThat(context.faq("   ", "MX")).isEmpty();
    }

    @Test
    void productContextIncludesImpactAndLowerFootprintAlternatives() {
        var impact = context.productImpact(product, "MX");
        assertThat(impact).isPresent();
        assertThat(impact.get().type()).isEqualTo(ContextBlockType.PRODUCT_IMPACT);
        assertThat(impact.get().data()).containsEntry("footprint_kg_co2e", "0.50");
        assertThat(context.alternatives(product, "MX"))
                .extracting(AiContextBlock::id)
                .hasSize(1)
                .allMatch(id -> id.startsWith("alt_"));
        assertThat(context.productImpact(UUID.randomUUID(), "MX")).isEmpty();
    }

    @Test
    void interactionIsPersistedWithReasonsAsJson() {
        interactions.record(new AgentInteractionRepository.Interaction(
                "MX", AgentIntent.FAQ, 0.812, ChatStatus.ANSWERED,
                List.of(EscalationReason.LOW_CONFIDENCE), 42, "¿Cómo se calcula la huella?"));

        Map<String, Object> row = jdbc.queryForMap("SELECT country, intent, confidence_global, status, "
                + "latency_ms, message_redacted, escalation_reasons FROM agent_interactions LIMIT 1");
        assertThat(row.get("country")).isEqualTo("MX");
        assertThat(row.get("intent")).isEqualTo("FAQ");
        assertThat(row.get("status")).isEqualTo("ANSWERED");
        assertThat(row.get("latency_ms")).isEqualTo(42);
        assertThat(row.get("message_redacted")).isEqualTo("¿Cómo se calcula la huella?");
        assertThat(String.valueOf(row.get("confidence_global"))).startsWith("0.812");
        assertThat(String.valueOf(row.get("escalation_reasons"))).contains("LOW_CONFIDENCE");
    }

    @Test
    void blockedMessageIsStoredWithoutSensitiveValues() {
        PiiRedactor.Result redacted = new PiiRedactor().redact("mi clabe es 032180000118359719");

        interactions.record(new AgentInteractionRepository.Interaction(
                "MX", null, null, ChatStatus.FALLBACK, List.of(EscalationReason.AI_UNAVAILABLE),
                7, redacted.text()));

        String stored = jdbc.queryForObject(
                "SELECT message_redacted FROM agent_interactions LIMIT 1", String.class);
        assertThat(stored).doesNotContain("032180000118359719");
        assertThat(stored).isEqualTo(PiiRedactor.BLOCKED);
    }

    @Test
    void sessionHourlyLimitIsEnforced() {
        String session = UUID.randomUUID().toString();
        assertThat(rateLimiter.checkSessionAndDaily(session).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.ALLOWED);
        assertThat(rateLimiter.checkSessionAndDaily(session).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.ALLOWED);

        AgentRateLimiter.Decision third = rateLimiter.checkSessionAndDaily(session);

        assertThat(third.kind()).isEqualTo(AgentRateLimiter.Decision.Kind.SESSION_LIMITED);
        assertThat(third.retryAfterSeconds()).isBetween(1L, 3_600L);
    }

    @Test
    void ipHourlyLimitIsEnforcedAcrossSessions() {
        String ip = "198.51.100.9";
        assertThat(rateLimiter.checkIp(ip).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.ALLOWED);
        assertThat(rateLimiter.checkIp(ip).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.ALLOWED);

        assertThat(rateLimiter.checkIp(ip).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.IP_LIMITED);
    }

    @Test
    void dailyCapIsEnforcedAcrossSessionsAndIps() {
        assertThat(rateLimiter.checkSessionAndDaily(UUID.randomUUID().toString()).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.ALLOWED);
        assertThat(rateLimiter.checkSessionAndDaily(UUID.randomUUID().toString()).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.ALLOWED);

        assertThat(rateLimiter.checkSessionAndDaily(UUID.randomUUID().toString()).kind())
                .isEqualTo(AgentRateLimiter.Decision.Kind.DAILY_REACHED);
    }

    @Test
    void purgeExpiredRemovesInteractionsOlderThanThirtyDays() {
        jdbc.update("INSERT INTO agent_interactions(id, occurred_at, message_redacted) "
                        + "VALUES (?, now() - interval '31 days', 'viejo'), (?, now(), 'nuevo')",
                UUID.randomUUID(), UUID.randomUUID());

        assertThat(interactions.purgeExpired()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agent_interactions", Long.class)).isEqualTo(1L);
    }

    @Test
    void purgeExpiredWindowsRemovesOnlyStaleBuckets() {
        jdbc.update("INSERT INTO agent_rate_limit_counters(bucket_key, window_start) "
                + "VALUES ('stale-bucket', now() - interval '72 hours'), ('fresh-bucket', now())");

        assertThat(rateLimiter.purgeExpiredWindows()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT bucket_key FROM agent_rate_limit_counters", String.class))
                .containsExactly("fresh-bucket");
    }
}
