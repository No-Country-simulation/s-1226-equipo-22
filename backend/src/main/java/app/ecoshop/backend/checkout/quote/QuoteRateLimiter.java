package app.ecoshop.backend.checkout.quote;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Límite local por instancia. No confía en cabeceras de IP aportadas por el cliente. */
@Component
public class QuoteRateLimiter {
    private static final int LIMIT = 120;
    private static final int MAX_CLIENTS = 10000;
    private final Clock clock;
    private final Map<String, Integer> counts = new HashMap<>();
    private long window = Long.MIN_VALUE;

    public QuoteRateLimiter() {
        this(Clock.systemUTC());
    }

    QuoteRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public synchronized void check(String client) {
        long minute = clock.instant().getEpochSecond() / 60;
        if (minute != window) {
            counts.clear();
            window = minute;
        }
        if (!counts.containsKey(client) && counts.size() >= MAX_CLIENTS) {
            throw limited();
        }
        int count = counts.getOrDefault(client, 0);
        if (count >= LIMIT) throw limited();
        counts.put(client, count + 1);
    }

    private static QuoteFailure limited() {
        return new QuoteFailure(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Se alcanzó el límite de consultas. Intente nuevamente más tarde.");
    }
}
