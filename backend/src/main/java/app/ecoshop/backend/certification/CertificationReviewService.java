package app.ecoshop.backend.certification;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.impact.ImpactService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class CertificationReviewService {
    private static final Set<String> REASONS =
            Set.of("ILLEGIBLE", "EXPIRED_DOCUMENT", "NOT_MATCHING_BRAND", "NOT_MATCHING_TYPE", "OTHER");

    public record Review(String decision, String issuer, String certificateNumber, LocalDate validUntil,
            String reason, String explanation) {}
    public record Result(UUID id, String status, String message) {}

    private final PlatformAuthorization authorization;
    private final CertificationRepository repository;
    private final AuditService audit;
    private final ImpactService impact;
    private final DemoProperties demo;
    private final ObjectMapper json;

    public CertificationReviewService(PlatformAuthorization authorization, CertificationRepository repository,
            AuditService audit, ImpactService impact, DemoProperties demo, ObjectMapper json) {
        this.authorization = authorization;
        this.repository = repository;
        this.audit = audit;
        this.impact = impact;
        this.demo = demo;
        this.json = json;
    }

    @Transactional
    public Result review(UUID id, Review review) {
        UUID actor = authorization.requireAdmin().id();
        var current = repository.find(id, true).orElseThrow(() -> new ApiException(
                ErrorCode.CERTIFICATION_NOT_FOUND, HttpStatus.NOT_FOUND, "Certification not found."));
        if (!"PENDING_REVIEW".equals(current.status())) {
            throw new ApiException(ErrorCode.INVALID_REVIEW_STATE, HttpStatus.CONFLICT, "Certification is not pending review.");
        }
        if (review == null || !("APPROVE".equals(review.decision()) || "REJECT".equals(review.decision()))) {
            throw invalid();
        }
        String issuer = review.issuer() == null ? current.issuer() : review.issuer().trim();
        String number = review.certificateNumber() == null ? current.certificateNumber() : review.certificateNumber().trim();
        LocalDate until = review.validUntil() == null ? current.validUntil() : review.validUntil();
        boolean approved = "APPROVE".equals(review.decision());
        // Optional corrections may be omitted, but supplied values must satisfy the same
        // non-blank requirement as a new submission, regardless of the final decision.
        if (blank(issuer) || blank(number)) throw invalid();
        if (approved && (blank(current.type()) || blank(issuer) || blank(number) || until == null
                || until.isBefore(LocalDate.now(ZoneOffset.UTC))
                || blank(current.documentFileId()) || blank(current.documentPath()))) throw invalid();
        if (!approved && (review.reason() == null || !REASONS.contains(review.reason())
                || ("OTHER".equals(review.reason()) && blank(review.explanation())))) throw invalid();
        String status = approved ? "VERIFIED" : "REJECTED";
        String reason = approved ? null : review.reason();
        repository.updateReview(id, status, issuer, number, until, reason, actor);
        var snapshot = new LinkedHashMap<String, Object>();
        snapshot.put("before", fields(current.issuer(), current.certificateNumber(), current.validUntil()));
        snapshot.put("after", fields(issuer, number, until));
        snapshot.put("type", current.type());
        snapshot.put("brand_id", current.brandId());
        snapshot.put("document_file_id", current.documentFileId());
        snapshot.put("status", status);
        snapshot.put("reason", reason);
        snapshot.put("explanation", approved ? null : review.explanation());
        repository.appendReviewHistory(id, actor, review.decision(), json.writeValueAsString(snapshot));
        audit.record(actor, "CERTIFICATION_REVIEWED", "CERTIFICATION", id, Map.of("decision", review.decision()));
        if (approved) {
            for (UUID product : repository.products(id)) impact.publishIfChanged(product, demo.country());
        }
        return new Result(id, status, "Revisión de certificación registrada correctamente");
    }

    private static Map<String, Object> fields(String issuer, String number, LocalDate date) {
        var values = new LinkedHashMap<String, Object>();
        values.put("issuer", issuer);
        values.put("certificate_number", number);
        values.put("valid_until", date == null ? null : date.toString());
        return values;
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static ApiException invalid() {
        return new ApiException(ErrorCode.REVIEW_VALIDATION_FAILED, HttpStatus.BAD_REQUEST, "Invalid certification review.");
    }
}
