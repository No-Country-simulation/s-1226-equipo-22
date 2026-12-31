package app.ecoshop.backend.certification;

import java.util.UUID;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CertificationReviewController {
    private final CertificationReviewService service;

    public CertificationReviewController(CertificationReviewService service) { this.service = service; }

    @PatchMapping("/api/v1/admin/certifications/{id}/review")
    public CertificationReviewService.Result review(@PathVariable UUID id,
            @RequestBody CertificationReviewService.Review request) {
        return service.review(id, request);
    }
}
