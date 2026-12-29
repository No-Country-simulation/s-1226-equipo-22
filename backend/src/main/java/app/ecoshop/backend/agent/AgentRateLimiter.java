package app.ecoshop.backend.agent;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Límites de uso del agente (ARCHITECTURE §18.1), respaldados por la tabla durable
 * {@code agent_rate_limit_counters} para sobrevivir a reinicios. Cuenta por ventana:
 *
 * <ul>
 *   <li>Por sesión y hora → 20 mensajes ({@code 429 RATE_LIMITED} con {@code Retry-After}).
 *   <li>Por IP y hora → 60 mensajes ({@code 429 RATE_LIMITED} con {@code Retry-After}).
 *   <li>Tope diario global → 500 mensajes (respuestas en {@code FALLBACK} con {@code AI_UNAVAILABLE}).
 * </ul>
 *
 * <p>Los identificadores de sesión e IP se guardan solo como hash SHA-256 en la clave del cubo; la
 * IP nunca se persiste en claro. Las ventanas se calculan en UTC (hora y día de epoch). El orden de
 * comprobación es sesión → IP → tope diario; los contadores se incrementan de forma atómica con
 * {@code INSERT ... ON CONFLICT DO UPDATE}, por lo que no requieren una transacción externa.
 */
@Component
public class AgentRateLimiter {

    private static final long SECONDS_PER_HOUR = 3_600L;
    private static final long SECONDS_PER_DAY = 86_400L;

    private final NamedParameterJdbcTemplate jdbc;
    private final AgentProperties properties;

    public AgentRateLimiter(NamedParameterJdbcTemplate jdbc, AgentProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** Resultado de la comprobación de límites. */
    public record Decision(Kind kind, long retryAfterSeconds) {

        public enum Kind {
            ALLOWED,
            /** Se alcanzó el límite por hora de la sesión. */
            SESSION_LIMITED,
            /** Se alcanzó el límite por hora de la IP. */
            IP_LIMITED,
            /** Se alcanzó el tope diario del agente. */
            DAILY_REACHED
        }

        static Decision allowed() {
            return new Decision(Kind.ALLOWED, 0);
        }
    }

    /**
     * Comprueba e incrementa los contadores de la solicitud actual. Devuelve {@code ALLOWED} cuando
     * ninguno se supera; en otro caso indica qué límite se alcanzó y cuándo se reinicia la ventana.
     */
    public Decision check(String sessionId, String clientIp) {
        long now = Instant.now().getEpochSecond();
        long hourStart = now - (now % SECONDS_PER_HOUR);
        long retryAfterHour = SECONDS_PER_HOUR - (now % SECONDS_PER_HOUR);

        long sessionCount = increment("hour:session:" + digest(sessionId) + ":" + hourStart, hourStart);
        if (sessionCount > properties.getSessionHourlyLimit()) {
            return new Decision(Decision.Kind.SESSION_LIMITED, retryAfterHour);
        }

        long ipCount = increment("hour:ip:" + digest(clientIp) + ":" + hourStart, hourStart);
        if (ipCount > properties.getIpHourlyLimit()) {
            return new Decision(Decision.Kind.IP_LIMITED, retryAfterHour);
        }

        long dayStart = now - (now % SECONDS_PER_DAY);
        long dailyCount = increment("daily:" + dayStart, dayStart);
        if (dailyCount > properties.getDailyLimit()) {
            return new Decision(Decision.Kind.DAILY_REACHED, SECONDS_PER_DAY - (now % SECONDS_PER_DAY));
        }

        return Decision.allowed();
    }

    private long increment(String bucketKey, long windowStartEpochSecond) {
        OffsetDateTime windowStart = OffsetDateTime.ofInstant(
                Instant.ofEpochSecond(windowStartEpochSecond), ZoneOffset.UTC);
        var params = new MapSqlParameterSource("key", bucketKey).addValue("windowStart", windowStart);
        Integer count = jdbc.queryForObject("""
                INSERT INTO agent_rate_limit_counters (bucket_key, window_start, count, updated_at)
                VALUES (:key, :windowStart, 1, now())
                ON CONFLICT (bucket_key) DO UPDATE
                SET count = agent_rate_limit_counters.count + 1, updated_at = now()
                RETURNING count
                """, params, Integer.class);
        return count == null ? 1L : count;
    }

    private static String digest(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }
}
