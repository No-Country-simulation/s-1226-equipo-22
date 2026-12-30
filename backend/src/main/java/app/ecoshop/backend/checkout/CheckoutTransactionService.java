package app.ecoshop.backend.checkout;

import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.inventory.InventoryProperties;
import app.ecoshop.backend.inventory.InventoryService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unidades transaccionales del checkout (ARCHITECTURE §18.3).
 *
 * <p>La creación del pedido y la reserva de stock se confirman juntas; la preferencia de pago se crea
 * fuera de la transacción y su persistencia se confirma aparte. Un fallo definitivo se compensa
 * cancelando el pedido y liberando el stock.
 */
@Service
public class CheckoutTransactionService {

    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(48);

    private final CheckoutRepository repository;
    private final InventoryService inventory;
    private final InventoryProperties inventoryProperties;

    public CheckoutTransactionService(CheckoutRepository repository, InventoryService inventory,
            InventoryProperties inventoryProperties) {
        this.repository = repository;
        this.inventory = inventory;
        this.inventoryProperties = inventoryProperties;
    }

    public record Started(UUID orderId, Instant reservationExpiresAt) {}

    /** Transacción 1: marcador de idempotencia, pedido, líneas, instantáneas y reserva de stock. */
    @Transactional
    public Started start(UUID userId, String key, String requestHash, List<CheckoutRepository.NewLine> lines,
            CheckoutModels.ShippingAddress address, String country, String currency, BigDecimal itemsTotal,
            BigDecimal shippingTotal, BigDecimal total, BigDecimal footprint, BigDecimal avoided,
            String factorVersion) {
        if (!repository.lockAndValidateCatalog(lines, country, currency)) {
            throw new ApiException(ErrorCode.PRICE_CHANGED, HttpStatus.CONFLICT,
                    "El catálogo cambió durante el checkout. Vuelva a cotizar e intente con una clave nueva.");
        }
        UUID orderId = UuidV7.generate();
        repository.insertIdempotency(UuidV7.generate(), key, userId, requestHash,
                "{\"order_id\":\"" + orderId + "\"}", Instant.now().plus(IDEMPOTENCY_TTL));
        repository.insertOrder(orderId, userId, country, currency, itemsTotal, shippingTotal, total,
                address, footprint, avoided, factorVersion);
        repository.insertItems(orderId, lines);
        Instant expiresAt = Instant.now()
                .plus(Duration.ofMinutes(inventoryProperties.reservationTtlMinutes()));
        inventory.reserve(orderId, expiresAt);
        return new Started(orderId, expiresAt);
    }

    /** Transacción 2: guardar el pago y la URL, y fijar la respuesta final de idempotencia. */
    @Transactional
    public CheckoutModels.Response complete(UUID userId, String key, UUID orderId, BigDecimal amount,
            String preferenceId, String redirectUrl) {
        repository.insertPayment(orderId, preferenceId, amount, redirectUrl);
        CheckoutModels.Response response = repository.read(orderId).orElseThrow();
        repository.updateSnapshot(userId, key, repository.serialize(response));
        return response;
    }

    /** Compensación: cancelar el pedido y liberar el stock cuando la preferencia falla de forma definitiva. */
    @Transactional
    public void compensate(UUID orderId) {
        var status = repository.orderStatus(orderId);
        if (status.isPresent() && "PENDING_PAYMENT".equals(status.get())) {
            inventory.release(orderId);
            repository.updateOrderStatus(orderId, "CANCELLED");
        }
    }
}
