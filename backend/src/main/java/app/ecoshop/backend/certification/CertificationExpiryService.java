package app.ecoshop.backend.certification;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.impact.ImpactService;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CertificationExpiryService {
    private final CertificationRepository repository;
    private final ImpactService impact;
    private final AuditService audit;
    private final DemoProperties demo;

    public CertificationExpiryService(CertificationRepository repository, ImpactService impact,
            AuditService audit, DemoProperties demo) {
        this.repository = repository;
        this.impact = impact;
        this.audit = audit;
        this.demo = demo;
    }

    @Transactional
    public void expire(UUID id) {
        if (repository.find(id, true).isEmpty() || !repository.expire(id)) return;
        repository.appendHistory(id, null, "EXPIRE");
        audit.record(null, "CERTIFICATION_EXPIRED", "CERTIFICATION", id, Map.of());
        for (UUID product : repository.products(id)) {
            impact.publishIfChanged(product, demo.country());
        }
    }
}
