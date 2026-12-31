package app.ecoshop.backend.support;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

@RestController
public class SupportController {
    private final SupportService service;
    private final ObjectMapper json;
    public SupportController(SupportService service, ObjectMapper json) { this.service = service; this.json = json; }
    @PostMapping("/api/v1/support/requests")
    public ResponseEntity<Map<String, UUID>> submit(HttpServletRequest request) throws IOException {
        byte[] body = request.getInputStream().readNBytes(8193);
        if (body.length > 8192) throw new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST, "Request too large.");
        SupportService.Submission input;
        try { input = json.readValue(body, SupportService.Submission.class); }
        catch (JacksonException ex) { throw new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST, "Invalid JSON."); }
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", service.submit(input, request.getRemoteAddr())));
    }
    @GetMapping("/api/v1/admin/support-requests")
    public ResponseEntity<List<SupportRepository.Request>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
    }
    @PatchMapping("/api/v1/admin/support-requests/{id}")
    public Map<String, String> close(@PathVariable UUID id, @RequestBody SupportService.Closure body) {
        return service.close(id, body);
    }
}
