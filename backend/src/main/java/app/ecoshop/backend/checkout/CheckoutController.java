package app.ecoshop.backend.checkout;

import app.ecoshop.backend.security.CurrentUserProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Creación de pedido y preferencia de pago (ARCHITECTURE §3.2, §3.5). Exige sesión CUSTOMER y la
 * cabecera {@code Idempotency-Key}; el resultado es el pedido canónico (§6.2) con {@code 201 Created}.
 */
@RestController
@RequestMapping("/api/v1/checkout")
public class CheckoutController {

    private final CheckoutService service;
    private final CurrentUserProvider users;

    public CheckoutController(CheckoutService service, CurrentUserProvider users) {
        this.service = service;
        this.users = users;
    }

    @PostMapping
    public ResponseEntity<CheckoutModels.Response> checkout(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody CheckoutModels.Request body) {
        var user = users.requireCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED).body(service.confirm(idempotencyKey, body, user));
    }
}
