package app.ecoshop.backend.certification;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CertificationQueryService {
    public record Summary(UUID id, UUID brandId, String type, String status, String issuer,
            String certificateNumber, LocalDate validUntil, String rejectReason) {}

    private final PlatformAuthorization authorization;
    private final CertificationRepository repository;

    public CertificationQueryService(PlatformAuthorization authorization, CertificationRepository repository) {
        this.authorization = authorization;
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public java.util.List<Summary> pending() {
        authorization.requireAdmin();
        return repository.pending().stream().map(this::summary).toList();
    }

    @Transactional(readOnly = true)
    public Summary detail(UUID id) {
        authorization.requireAdmin();
        return summary(repository.find(id, false).orElseThrow(() -> new ApiException(
                ErrorCode.CERTIFICATION_NOT_FOUND, HttpStatus.NOT_FOUND, "Certification not found.")));
    }

    private Summary summary(CertificationRepository.Certification certification) {
        return new Summary(certification.id(), certification.brandId(), certification.type(), certification.status(),
                certification.issuer(), certification.certificateNumber(), certification.validUntil(), certification.rejectReason());
    }
}
