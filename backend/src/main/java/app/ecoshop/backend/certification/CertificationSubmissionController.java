package app.ecoshop.backend.certification;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/brand/certifications")
public class CertificationSubmissionController {
    private final CertificationSubmissionService service;
    public CertificationSubmissionController(CertificationSubmissionService service) { this.service = service; }
    @GetMapping
    public List<CertificationQueryService.Summary> list() { return service.list(); }
    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<Map<String, UUID>> submit(@RequestParam String type, @RequestParam String issuer,
            @RequestParam String certificateNumber, @RequestParam LocalDate validUntil, @RequestParam MultipartFile document) {
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", service.submit(type, issuer, certificateNumber, validUntil, document)));
    }
}
