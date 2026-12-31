package app.ecoshop.backend.support;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EmailWorker {
    private static final Logger log = LoggerFactory.getLogger(EmailWorker.class);
    private static final long[] DELAYS = {60, 300, 900, 3600};
    private final EmailQueueStore store;
    private final EmailJSEmailAdapter adapter;
    private final long maxRetryAfter;
    public EmailWorker(EmailQueueStore store, EmailJSEmailAdapter adapter,
            @Value("${SUPPORT_MAX_RETRY_AFTER_SECONDS:86400}") long maxRetryAfter) {
        this.store = store; this.adapter = adapter; this.maxRetryAfter = Math.max(1, maxRetryAfter);
    }
    @Scheduled(fixedDelay = 30000)
    public void run() {
        if (!adapter.configured()) return;
        try {
            for (int i = 0; i < 20; i++) {
                var next = store.claim();
                if (next.isEmpty()) break;
                var claim = next.get();
                process(claim);
                // Espacia peticiones también dentro de la misma instancia.
                if (i < 19) Thread.sleep(1100);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.warn("No se pudo procesar la cola de correo");
        }
    }

    void process(EmailQueueStore.Claim claim) {
        try {
            adapter.send(new EmailPort.Message(claim.recipient(), claim.subject(), claim.body()));
            store.sent(claim);
        } catch (EmailDeliveryException ex) {
            if (ex.kind() == EmailDeliveryException.Kind.TRANSIENT && claim.attempts() < 5) {
                long delay = DELAYS[claim.attempts() - 1];
                if (ex.retryAfterSeconds() != null) {
                    delay = Math.max(delay, Math.min(maxRetryAfter, Math.max(0, ex.retryAfterSeconds())));
                }
                store.retry(claim, Duration.ofSeconds(delay));
            } else {
                String code = ex.kind() == EmailDeliveryException.Kind.UNCERTAIN
                        ? "DELIVERY_UNCERTAIN" : "DELIVERY_FAILED";
                store.failed(claim, code);
                log.warn("Alerta de correo {} código {}", claim.id(), code);
            }
        }
    }
}
