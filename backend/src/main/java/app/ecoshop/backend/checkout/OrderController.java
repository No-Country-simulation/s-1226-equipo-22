package app.ecoshop.backend.checkout;

import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Verificación bajo demanda del pago de un pedido (ARCHITECTURE §3.2, §10.5). Exige sesión CUSTOMER
 * (solo el propio pedido) y limita a una verificación cada 10 segundos por usuario. Devuelve el pedido
 * canónico (§6.2) con el estado resultante.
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

    @PostMapping("/{id}/sync")
    public ResponseEntity<CheckoutModels.Response> sync(@PathVariable("id") UUID id) {
        var user = users.requireCurrentUser();
        return ResponseEntity.ok(service.sync(id, user));
    }
}
