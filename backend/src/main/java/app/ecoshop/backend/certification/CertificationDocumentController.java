package app.ecoshop.backend.certification;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CertificationDocumentController {
    private final CertificationDocumentService service;

    public CertificationDocumentController(CertificationDocumentService service) { this.service = service; }

    @GetMapping("/api/v1/admin/certifications/{id}/document")
    public ResponseEntity<Map<String, String>> admin(@PathVariable UUID id) {
        return response(service.adminDocument(id));
    }

    @GetMapping("/api/v1/brand/certifications/{id}/document")
    public ResponseEntity<Map<String, String>> brand(@PathVariable UUID id) {
        return response(service.brandDocument(id));
    }

    private ResponseEntity<Map<String, String>> response(String url) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("url", url));
    }
}
