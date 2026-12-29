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
 *   <li>Por IP y hora → 60 mensajes ({@code 429 RATE_LIMITED} con {@code Retry-After}). Se comprueba
 *       <strong>antes</strong> de verificar Turnstile: una IP que supera el límite no llega a
 *       provocar llamadas repetidas a {@code siteverify} con tokens inválidos.
 *   <li>Por sesión y hora → 20 mensajes ({@code 429 RATE_LIMITED} con {@code Retry-After}). Se
 *       comprueba después de resolver la sesión.
 *   <li>Tope diario global → 500 mensajes (respuestas en {@code FALLBACK} con {@code AI_UNAVAILABLE}).
 * </ul>
 *
 * <p>Cada solicitud incrementa su cubo de IP una sola vez ({@link #checkIp}); los cubos de sesión y
 * diario se incrementan después de autenticar ({@link #checkSessionAndDaily}), de modo que la misma
 * solicitud no se cuenta dos veces. Los identificadores de sesión e IP se guardan solo como hash
 * SHA-256 en la clave del cubo; la IP nunca se persiste en claro. Las ventanas se calculan en UTC
 * (hora y día de epoch) y los contadores se actualizan de forma atómica con
 * {@code INSERT ... ON CONFLICT DO UPDATE}, por lo que no requieren una transacción externa.
 */
@Component
public class AgentRateLimiter {

    private static final long SECONDS_PER_HOUR = 3_600L;
    private static final long SECONDS_PER_DAY = 86_400L;
    /**
     * Antigüedad mínima para purgar un cubo. La ventana más larga es la diaria; un cubo cuya ventana
     * ya pasó no puede volver a consultarse porque la clave incluye su inicio, así que conservar 48
     * horas cubre con margen la ventana vigente sin borrar ningún contador en uso.
     */
    private static final int PURGE_RETENTION_HOURS = 48;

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
     * Comprueba e incrementa el contador por IP de la solicitud. Se invoca antes de verificar
     * Turnstile: una IP que supera el límite recibe {@code 429} sin llegar a contactar a Cloudflare.
     */
    public Decision checkIp(String clientIp) {
        long now = Instant.now().getEpochSecond();
        long hourStart = now - (now % SECONDS_PER_HOUR);
        long ipCount = increment("hour:ip:" + digest(clientIp) + ":" + hourStart, hourStart);
        if (ipCount > properties.getIpHourlyLimit()) {
            return new Decision(Decision.Kind.IP_LIMITED, SECONDS_PER_HOUR - (now % SECONDS_PER_HOUR));
        }
        return Decision.allowed();
    }

    /**
     * Comprueba e incrementa los contadores por sesión y el tope diario. Se invoca después de
     * resolver la sesión, por lo que el cubo de IP de la misma solicitud no se vuelve a contar.
     */
    public Decision checkSessionAndDaily(String sessionId) {
        long now = Instant.now().getEpochSecond();
        long hourStart = now - (now % SECONDS_PER_HOUR);
        long sessionCount = increment("hour:session:" + digest(sessionId) + ":" + hourStart, hourStart);
        if (sessionCount > properties.getSessionHourlyLimit()) {
            return new Decision(Decision.Kind.SESSION_LIMITED, SECONDS_PER_HOUR - (now % SECONDS_PER_HOUR));
        }

        long dayStart = now - (now % SECONDS_PER_DAY);
        long dailyCount = increment("daily:" + dayStart, dayStart);
        if (dailyCount > properties.getDailyLimit()) {
            return new Decision(Decision.Kind.DAILY_REACHED, SECONDS_PER_DAY - (now % SECONDS_PER_DAY));
        }
        return Decision.allowed();
    }

    /**
     * Elimina los cubos de ventanas vencidas (más de {@value #PURGE_RETENTION_HOURS} horas). Evita el
     * crecimiento indefinido de {@code agent_rate_limit_counters}, cuyas claves son únicas por sesión
     * e IP. Devuelve el número de filas eliminadas.
     */
    public int purgeExpiredWindows() {
        return jdbc.getJdbcTemplate().update(
                "DELETE FROM agent_rate_limit_counters WHERE window_start < now() - interval '"
                        + PURGE_RETENTION_HOURS + " hours'");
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
