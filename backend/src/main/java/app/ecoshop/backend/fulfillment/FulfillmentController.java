package app.ecoshop.backend.fulfillment;

import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/brand")
public class FulfillmentController {
    private final FulfillmentService service;
    public FulfillmentController(FulfillmentService service) { this.service = service; }

    @GetMapping("/orders")
    public ResponseEntity<List<FulfillmentService.Order>> orders() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
    }

    @PatchMapping("/fulfillments/{id}")
    public FulfillmentService.Shipment update(@PathVariable UUID id, @RequestBody FulfillmentService.Update body) {
        return service.update(id, body);
    }
}
