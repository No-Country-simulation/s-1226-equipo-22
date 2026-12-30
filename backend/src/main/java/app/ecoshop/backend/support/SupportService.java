package app.ecoshop.backend.support;
import app.ecoshop.backend.agent.TurnstileVerifier;
import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class SupportService {
    public record Submission(String name, String email, String message, String country, String turnstileToken) {}
    public record Closure(String response, String idempotencyKey) {}
    private final SupportRepository requests;
    private final SupportAuthorization auth;
    private final SupportRateLimiter limiter;
    private final TurnstileVerifier turnstile;
    private final AuditService audit;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final DemoProperties demo;
    public SupportService(SupportRepository requests, SupportAuthorization auth, SupportRateLimiter limiter,
            TurnstileVerifier turnstile, AuditService audit, JdbcTemplate db, ObjectMapper json, DemoProperties demo) {
        this.requests = requests; this.auth = auth; this.limiter = limiter; this.turnstile = turnstile;
        this.audit = audit; this.db = db; this.json = json; this.demo = demo;
    }
    public UUID submit(Submission input, String ip) {
        limiter.checkIp(ip);
        if (input == null || input.name() == null || input.email() == null || input.message() == null) throw invalid();
        String name = input.name().trim();
        String email = input.email().trim().toLowerCase(Locale.ROOT);
        String message = input.message().trim();
        if (name.isEmpty() || name.length() > 120 || email.length() > 254
                || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || message.isEmpty() || message.length() > 3000
                || input.country() != null && !input.country().equals(demo.country())) throw invalid();
        if (!turnstile.verify(input.turnstileToken(), ip)) throw new ApiException(ErrorCode.CAPTCHA_FAILED,
                HttpStatus.BAD_REQUEST, "Captcha verification failed.");
        limiter.checkEmail(email);
        return persist(name, email, message, input.country());
    }
    private UUID persist(String name, String email, String message, String country) {
        UUID id = UuidV7.generate();
        requests.insert(id, email, name, message, country);
        return id;
    }
    public java.util.List<SupportRepository.Request> list() {
        auth.requireAdmin();
        return db.queryForList("select id from support_requests order by created_at desc limit 100", UUID.class)
                .stream().flatMap(id -> requests.find(id, false).stream()).toList();
    }
    @Transactional
    public Map<String, String> close(UUID id, Closure input) {
        UUID actor = auth.requireAdmin();
        if (input == null || input.response() == null || input.response().isBlank() || input.response().length() > 3000
                || input.idempotencyKey() == null || !input.idempotencyKey().matches("[A-Za-z0-9_-]{8,100}")) throw invalid();
        var request = requests.find(id, true).orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,
                HttpStatus.NOT_FOUND, "Support request not found."));
        String event = "support:" + id + ":" + input.idempotencyKey();
        if ("CLOSED".equals(request.status())) {
            Boolean same = db.queryForObject("select exists(select 1 from support_requests where id=? and closure_key=? and closure_hash=?)",
                    Boolean.class, id, input.idempotencyKey(), hash(input.response().trim()));
            if (Boolean.TRUE.equals(same)) return Map.of("status", "CLOSED");
            throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED, HttpStatus.CONFLICT, "Request already closed.");
        }
        requests.closeOpen(id, input.idempotencyKey(), hash(input.response().trim()));
        var payload = new LinkedHashMap<String, Object>();
        payload.put("subject", "Respuesta de EcoShop");
        payload.put("body", input.response().trim());
        db.update("""
                insert into email_outbox(id, type, to_address, payload, status, event_key, next_attempt_at)
                values (?, 'SUPPORT_RESPONSE', ?, ?::jsonb, 'PENDING', ?, now())
                """, UuidV7.generate(), request.email(), json.writeValueAsString(payload), event);
        audit.record(actor, "SUPPORT_CLOSED", "SUPPORT_REQUEST", id, Map.of("email_event", true));
        return Map.of("status", "CLOSED");
    }
    private static ApiException invalid() {
        return new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST, "Invalid support request.");
    }
    private static String hash(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
