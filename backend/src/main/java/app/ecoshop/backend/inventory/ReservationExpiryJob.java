package app.ecoshop.backend.inventory;

import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
public class ReservationExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);
    private final ReservationExpiryService expiry;
    private final List<ReservationPaymentProbe> probes;

    public ReservationExpiryJob(ReservationExpiryService expiry, List<ReservationPaymentProbe> probes) {
        this.expiry = expiry;
        this.probes = probes;
    }

    // Sin demora inicial, también procesa pendientes al arrancar.
    @Scheduled(fixedDelay = 300_000)
    public void run() {
        if (probes.size() != 1) {
            log.debug("Reservation expiry deferred: exactly one payment probe is required");
            return;
        }
        for (var candidate : expiry.due(Instant.now())) {
            try {
                var result = probes.getFirst().inspect(candidate.orderId(), candidate.country());
                if (result != null && result.state() != null) {
                    expiry.apply(candidate, result, Instant.now());
                }
            } catch (RuntimeException ex) {
                log.warn("Reservation expiry deferred for order {}", candidate.orderId(), ex);
            }
        }
    }
}
