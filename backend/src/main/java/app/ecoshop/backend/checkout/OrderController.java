package app.ecoshop.backend.checkout;

import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lectura de pedidos propios y verificación bajo demanda del pago (ARCHITECTURE §3.2, §6.2, §10.5).
 * La consulta nunca expone pedidos de otro cliente; la sincronización conserva su límite por usuario.
 */
@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderPaymentService service;
    private final CurrentUserProvider users;

    public OrderController(OrderPaymentService service, CurrentUserProvider users) {
        this.service = service;
        this.users = users;
    }

    @GetMapping
    public ResponseEntity<List<CheckoutModels.Response>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var user = users.requireCurrentUser();
        return ResponseEntity.ok(service.list(user, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CheckoutModels.Response> get(@PathVariable("id") UUID id) {
        var user = users.requireCurrentUser();
        return ResponseEntity.ok(service.get(id, user));
    }

    @PostMapping("/{id}/sync")
    public ResponseEntity<CheckoutModels.Response> sync(@PathVariable("id") UUID id) {
        var user = users.requireCurrentUser();
        return ResponseEntity.ok(service.sync(id, user));
    }
}
