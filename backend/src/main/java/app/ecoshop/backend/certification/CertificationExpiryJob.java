package app.ecoshop.backend.certification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CertificationExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(CertificationExpiryJob.class);
    private final CertificationRepository repository;
    private final CertificationExpiryService service;

    public CertificationExpiryJob(CertificationRepository repository, CertificationExpiryService service) {
        this.repository = repository;
        this.service = service;
    }

    @Scheduled(cron = "0 0 0 * * *", zone = "UTC")
    public void run() {
        try {
            for (var id : repository.expired()) {
                try {
                    service.expire(id);
                } catch (RuntimeException ex) {
                    log.warn("No se pudo procesar la expiración de certificación {}", id);
                }
            }
        } catch (RuntimeException ex) {
            log.warn("No se pudo consultar la expiración de certificaciones");
        }
    }
}
