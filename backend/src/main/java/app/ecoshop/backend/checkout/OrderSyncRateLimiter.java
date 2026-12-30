package app.ecoshop.backend.checkout;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Límite local por instancia para {@code POST /orders/{id}/sync}: una verificación cada 10 segundos
 * por usuario (ARCHITECTURE §3.2). No confía en cabeceras del cliente.
 */
@Component
public class OrderSyncRateLimiter {

    static final Duration INTERVAL = Duration.ofSeconds(10);
    private static final int MAX_CLIENTS = 10000;

    private final Clock clock;
    private final Map<UUID, Instant> lastSync = new HashMap<>();

    public OrderSyncRateLimiter() {
        this(Clock.systemUTC());
    }

    OrderSyncRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public synchronized void check(UUID userId) {
        Instant now = clock.instant();
        Instant previous = lastSync.get(userId);
        if (previous != null) {
            if (now.isBefore(previous.plus(INTERVAL))) throw limited();
        } else if (lastSync.size() >= MAX_CLIENTS) {
            prune(now);
            if (lastSync.size() >= MAX_CLIENTS) throw limited();
        }
        lastSync.put(userId, now);
    }

    private void prune(Instant now) {
        Instant threshold = now.minus(INTERVAL);
        Iterator<Map.Entry<UUID, Instant>> entries = lastSync.entrySet().iterator();
        while (entries.hasNext()) {
            if (entries.next().getValue().isBefore(threshold)) entries.remove();
        }
    }

    private static ApiException limited() {
        return new ApiException(ErrorCode.RATE_LIMITED, HttpStatus.TOO_MANY_REQUESTS,
                "Se alcanzó el límite de verificaciones. Intente nuevamente en unos segundos.");
    }
}
