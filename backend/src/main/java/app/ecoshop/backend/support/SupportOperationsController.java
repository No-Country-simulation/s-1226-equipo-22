package app.ecoshop.backend.support;

import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SupportOperationsController {
    private final SupportOperations operations;

    public SupportOperationsController(SupportOperations operations) {
        this.operations = operations;
    }

    @GetMapping("/api/v1/admin/support-operations")
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(operations.health());
    }
}
