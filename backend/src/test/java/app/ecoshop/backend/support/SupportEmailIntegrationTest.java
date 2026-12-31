package app.ecoshop.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.agent.TurnstileVerifier;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN",
        "SUPPORT_RATE_LIMIT_HMAC_KEY=integration-test-key"
})
@AutoConfigureMockMvc
@Testcontainers
class SupportEmailIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate db;
    @Autowired EmailQueueStore queue;
    @Autowired SupportService service;
    @Autowired SupportRepository requests;
    @Autowired UserRepository users;
    @Autowired SupportOperations operations;
    @Autowired MockMvc mockMvc;
    @MockitoBean TurnstileVerifier turnstile;

    @BeforeEach void isolateDatabaseRows() {
        db.update("delete from email_outbox");
        db.update("delete from support_requests");
        db.update("update email_dispatch_gate set next_at=now() where singleton=1");
    }

    @AfterEach void clearSecurityContext() { SecurityContextHolder.clearContext(); }

    @Test void postgresMigrationCreatesSupportSchemaAndIndexes() {
        assertThat(db.queryForObject("select count(*) from information_schema.columns where table_schema='public' and table_name='support_requests' and column_name in ('closed_at','closure_key','closure_hash')", Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject("select count(*) from information_schema.tables where table_schema='public' and table_name in ('support_rate_limits','email_dispatch_gate')", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from pg_indexes where schemaname='public' and indexname in ('ix_email_outbox_due','ix_support_open_age')", Integer.class)).isEqualTo(2);
    }

    @Test void simultaneousWorkersCannotClaimTheSameOutboxEvent() throws Exception {
        var firstId = outbox("one@example.test", "worker-one");
        var secondId = outbox("two@example.test", "worker-two");
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { start.await(); return queue.claim(); });
            var b = pool.submit(() -> { start.await(); return queue.claim(); });
            var results = List.of(a.get(), b.get());
            var claimed = results.stream().flatMap(java.util.Optional::stream).toList();
            assertThat(claimed).hasSize(1);
            assertThat(claimed.getFirst().id()).isIn(firstId, secondId);
            assertThat(db.queryForObject("select count(*) from email_outbox where lease_token is not null", Integer.class)).isEqualTo(1);
        }
        db.update("update email_dispatch_gate set next_at=now()-interval '1 second' where singleton=1");
        var next = queue.claim().orElseThrow();
        assertThat(next.id()).isNotEqualTo(db.queryForObject("select id from email_outbox where lease_token <> ?", UUID.class, next.lease()));
    }

    @Test void expiredLeaseGoesToManualReviewAndStaleWorkerCannotOverwriteIt() {
        var id = outbox("lease@example.test", "lease-event");
        var claim = queue.claim().orElseThrow();
        assertThat(claim.id()).isEqualTo(id);
        db.update("update email_outbox set lease_until=now()-interval '1 second' where id=?", id);
        assertThat(queue.claim()).isEmpty();
        queue.sent(claim);
        assertThat(db.queryForObject("select status || ':' || last_error_code from email_outbox where id=?", String.class, id))
                .isEqualTo("FAILED:DELIVERY_UNCERTAIN");
    }

    @Test void administrativeCloseIsIdempotentAndRejectsKeyReuse() {
        setIdentity("admin-close", true);
        var actorId = createUser("admin-close", true);
        var requestId = createRequest();
        var closed = service.close(requestId, new SupportService.Closure("We received your request.", "close-key-001"));
        assertThat(closed).containsEntry("status", "CLOSED");
        assertThat(service.close(requestId, new SupportService.Closure("We received your request.", "close-key-001")))
                .containsEntry("status", "CLOSED");
        assertThat(db.queryForObject("select count(*) from email_outbox where event_key like ?", Integer.class, "support:" + requestId + ":%" )).isEqualTo(1);
        assertThat(db.queryForObject("select count(*) from audit_log where actor_id=? and entity_id=? and action='SUPPORT_CLOSED'", Integer.class, actorId, requestId)).isEqualTo(1);
        assertThat(operations.health()).containsKeys("email_configured", "pending", "failed");
        assertThatThrownBy(() -> service.close(requestId, new SupportService.Closure("Different response.", "close-key-001")))
                .isInstanceOf(ApiException.class);
    }

    @Test void ordinaryUserCannotListOrCloseSupportRequests() {
        setIdentity("ordinary-support-user", false);
        createUser("ordinary-support-user", false);
        assertThatThrownBy(() -> service.list()).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.close(UUID.randomUUID(), new SupportService.Closure("Reply", "close-key-002")))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> operations.health()).isInstanceOf(ApiException.class);
    }

    @Test void outboxFailureRollsBackCloseAndAuditTogether() {
        setIdentity("admin-rollback", true);
        UUID actorId = createUser("admin-rollback", true);
        UUID requestId = createRequest();
        String key = "close-key-rollback";
        db.update("insert into email_outbox(id,type,to_address,payload,status,event_key) values (?, 'SUPPORT_RESPONSE', 'other@example.test', '{}'::jsonb, 'PENDING', ?)",
                UUID.randomUUID(), "support:" + requestId + ":" + key);

        assertThatThrownBy(() -> service.close(requestId, new SupportService.Closure("Reply", key)))
                .isInstanceOf(RuntimeException.class);
        assertThat(db.queryForObject("select status from support_requests where id=?", String.class, requestId)).isEqualTo("OPEN");
        assertThat(db.queryForObject("select count(*) from audit_log where actor_id=? and entity_id=? and action='SUPPORT_CLOSED'", Integer.class, actorId, requestId)).isZero();
    }

    @Test void purgeRemovesExpiredClosedAndFinishedMailButKeepsOpenAndPendingRows() {
        UUID expiredClosed = createRequest();
        requests.closeOpen(expiredClosed, "purge-key", "hash");
        db.update("update support_requests set closed_at=now()-interval '91 days' where id=?", expiredClosed);
        UUID open = createRequest();
        UUID sent = outbox("sent@example.test", "purge-sent");
        UUID failed = outbox("failed@example.test", "purge-failed");
        UUID pending = outbox("pending@example.test", "purge-pending");
        db.update("update email_outbox set status='SENT', sent_at=now()-interval '31 days' where id=?", sent);
        db.update("update email_outbox set status='FAILED', failed_at=now()-interval '31 days' where id=?", failed);

        operations.purge();

        assertThat(db.queryForObject("select count(*) from support_requests where id=?", Integer.class, expiredClosed)).isZero();
        assertThat(db.queryForObject("select count(*) from support_requests where id=? and status='OPEN'", Integer.class, open)).isEqualTo(1);
        assertThat(db.queryForObject("select count(*) from email_outbox where id in (?,?)", Integer.class, sent, failed)).isZero();
        assertThat(db.queryForObject("select count(*) from email_outbox where id=? and status='PENDING'", Integer.class, pending)).isEqualTo(1);
    }

    @Test void unauthenticatedOperationsAreRejected() {
        assertThatThrownBy(() -> service.list()).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> operations.health()).isInstanceOf(ApiException.class);
    }

    @Test void invalidTurnstileUsesForbiddenOnThePublicHttpEndpoint() throws Exception {
        when(turnstile.verify(org.mockito.ArgumentMatchers.eq("invalid-token"), anyString())).thenReturn(false);

        mockMvc.perform(post("/api/v1/support/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Customer\",\"email\":\"captcha-check@example.test\",\"message\":\"Need assistance\",\"turnstile_token\":\"invalid-token\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CAPTCHA_FAILED"));
    }

    @Test void publicSupportRateLimitReturnsRetryAfter() throws Exception {
        when(turnstile.verify(org.mockito.ArgumentMatchers.eq("invalid-token"), anyString())).thenReturn(false);
        String remoteIp = "support-test-" + UUID.randomUUID();
        String body = "{\"name\":\"Customer\",\"email\":\"rate-check@example.test\",\"message\":\"Need assistance\",\"turnstile_token\":\"invalid-token\"}";
        for (int attempt = 0; attempt < 5; attempt++) {
            mockMvc.perform(post("/api/v1/support/requests")
                            .with(request -> { request.setRemoteAddr(remoteIp); return request; })
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(post("/api/v1/support/requests")
                        .with(request -> { request.setRemoteAddr(remoteIp); return request; })
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    private UUID createRequest() {
        UUID id = UUID.randomUUID();
        requests.insert(id, "customer@example.test", "Customer", "Help", "MX");
        return id;
    }

    private UUID outbox(String recipient, String eventKey) {
        UUID id = UUID.randomUUID();
        db.update("insert into email_outbox(id,type,to_address,payload,status,event_key,next_attempt_at) values (?, 'SUPPORT_RESPONSE', ?, '{\"subject\":\"subject\",\"body\":\"body\"}'::jsonb, 'PENDING', ?, now())", id, recipient, eventKey);
        return id;
    }

    private UUID createUser(String subject, boolean admin) {
        UUID id = UUID.randomUUID();
        db.update("insert into users(id,auth_subject,email,is_platform_admin) values (?,?,?,?)", id, subject,
                subject + "@example.test", admin);
        return id;
    }

    private void setIdentity(String subject, boolean admin) {
        var jwt = Jwt.withTokenValue("integration-token").header("alg", "none").subject(subject)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(jwt, "n/a", List.of()));
    }
}
