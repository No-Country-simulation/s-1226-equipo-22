package app.ecoshop.backend.support;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class SupportRateLimiter {
    private final JdbcTemplate db;
    private final String key;
    private final int hourly;
    private final int daily;
    private final int emailDaily;
    public SupportRateLimiter(JdbcTemplate db, @Value("${SUPPORT_RATE_LIMIT_HMAC_KEY:}") String key,
            @Value("${SUPPORT_IP_HOURLY_LIMIT:5}") int hourly, @Value("${SUPPORT_IP_DAILY_LIMIT:20}") int daily,
            @Value("${SUPPORT_EMAIL_DAILY_LIMIT:3}") int emailDaily) {
        this.db = db;
        this.key = key;
        this.hourly = Math.max(1, hourly);
        this.daily = Math.max(1, daily);
        this.emailDaily = Math.max(1, emailDaily);
    }
    public void checkIp(String ip) {
        check("ip-hour", ip, 3600, hourly);
        check("ip-day", ip, 86400, daily);
    }
    public void checkEmail(String email) { check("email-day", email, 86400, emailDaily); }
    private void check(String kind, String value, long seconds, int limit) {
        if (key == null || key.isBlank()) throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE,
                HttpStatus.SERVICE_UNAVAILABLE, "Support rate limiting is unavailable.");
        long now = Instant.now().getEpochSecond();
        long start = now - Math.floorMod(now, seconds);
        String bucket = kind + ":" + digest(value) + ":" + start;
        Integer count = db.queryForObject("""
                insert into support_rate_limits(bucket_key, window_start, count) values (?, ?, 1)
                on conflict(bucket_key) do update set count = least(support_rate_limits.count + 1, 2147483646)
                returning count
                """, Integer.class, bucket, OffsetDateTime.ofInstant(Instant.ofEpochSecond(start), ZoneOffset.UTC));
        if (count != null && count > limit) {
            long retryAfterSeconds = Math.max(1, start + seconds - now);
            throw new ApiException(ErrorCode.RATE_LIMITED, HttpStatus.TOO_MANY_REQUESTS,
                    "Too many support requests.", null, retryAfterSeconds);
        }
    }
    private String digest(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) { throw new IllegalStateException("HMAC unavailable", ex); }
    }
}
