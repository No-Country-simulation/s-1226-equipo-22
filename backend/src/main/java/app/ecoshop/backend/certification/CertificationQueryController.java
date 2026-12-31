package app.ecoshop.backend.certification;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/certifications")
public class CertificationQueryController {
    private final CertificationQueryService service;

    public CertificationQueryController(CertificationQueryService service) {
        this.service = service;
    }

    @GetMapping
    public List<CertificationQueryService.Summary> pending(@RequestParam(defaultValue = "PENDING_REVIEW") String status) {
        if (!"PENDING_REVIEW".equals(status)) {
            throw new IllegalArgumentException("Unsupported certification status.");
        }
        return service.pending();
    }

    @GetMapping("/{id}")
    public CertificationQueryService.Summary detail(@PathVariable UUID id) {
        return service.detail(id);
    }
}