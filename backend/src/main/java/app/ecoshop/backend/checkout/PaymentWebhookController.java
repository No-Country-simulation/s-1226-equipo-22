package app.ecoshop.backend.checkout;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Webhook de Mercado Pago; el estado del cuerpo nunca confirma ni modifica un pago (§10.4). */
@RestController
@RequestMapping("/api/v1/webhooks/mercadopago")
public class PaymentWebhookController {

    private final PaymentWebhookService service;

    public PaymentWebhookController(PaymentWebhookService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Void> receive(
            @RequestParam("country") String country,
            @RequestParam(name = "data.id", required = false) String queryDataId,
            @RequestParam(name = "topic", required = false) String topic,
            @RequestHeader(name = "x-request-id", required = false) String requestId,
            @RequestHeader(name = "x-signature", required = false) String signature,
            @RequestBody(required = false) Notification notification) {
        String bodyDataId = notification == null || notification.data() == null
                ? null : notification.data().id();
        String dataId = hasText(queryDataId) ? queryDataId : bodyDataId;
        String type = notification != null && hasText(notification.type()) ? notification.type() : topic;
        service.receive(country, dataId, requestId, signature, type);
        return ResponseEntity.ok().build();
    }

    public record Notification(String type, Data data) {
        public record Data(String id) {}
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
