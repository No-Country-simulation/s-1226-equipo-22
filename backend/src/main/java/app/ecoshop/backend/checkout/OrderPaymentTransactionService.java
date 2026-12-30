package app.ecoshop.backend.checkout;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.inventory.InventoryProperties;
import app.ecoshop.backend.inventory.InventoryService;
import app.ecoshop.backend.payment.PaymentProvider;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unidades transaccionales de la confirmación de pago (ARCHITECTURE §7.2, §10.4).
 *
 * <p>Cada transición del pedido a {@code PAID} consume el stock reservado y crea los renglones de
 * entrega en la misma transacción. La nueva reserva por pago tardío se separa del reembolso: si la
 * re-reserva falla por falta de stock, su transacción se revierte y el reembolso corre aparte.
 */
@Service
public class OrderPaymentTransactionService {

    private final CheckoutRepository repository;
    private final OrderPaymentRepository payments;
    private final InventoryService inventory;
    private final InventoryProperties inventoryProperties;

    public OrderPaymentTransactionService(CheckoutRepository repository, OrderPaymentRepository payments,
            InventoryService inventory, InventoryProperties inventoryProperties) {
        this.repository = repository;
        this.payments = payments;
        this.inventory = inventory;
        this.inventoryProperties = inventoryProperties;
    }

    /** Un pedido {@code PENDING_PAYMENT} con pago aprobado pasa a {@code PAID}. */
    @Transactional
    public CheckoutModels.Response markPaid(UUID orderId, PaymentProvider.Payment payment) {
        String status = payments.lockStatus(orderId).orElseThrow(OrderPaymentTransactionService::missing);
        if ("PAID".equals(status)) {
            return repository.read(orderId).orElseThrow(OrderPaymentTransactionService::missing);
        }
        if (!"PENDING_PAYMENT".equals(status)) {
            throw invalidState();
        }
        inventory.consume(orderId);
        payments.markPaymentApproved(orderId, payment.providerPaymentId(), payment.method());
        payments.insertFulfillments(orderId);
        repository.updateOrderStatus(orderId, "PAID");
        return repository.read(orderId).orElseThrow(OrderPaymentTransactionService::missing);
    }

    /** Pago tardío: intenta reservar de nuevo el stock y, si alcanza, pasa a {@code PAID} (§10.4). */
    @Transactional
    public CheckoutModels.Response reholdAndPay(UUID orderId, PaymentProvider.Payment payment) {
        String status = payments.lockStatus(orderId).orElseThrow(OrderPaymentTransactionService::missing);
        if ("PAID".equals(status)) {
            return repository.read(orderId).orElseThrow(OrderPaymentTransactionService::missing);
        }
        if (!"EXPIRED".equals(status)) {
            throw invalidState();
        }
        Instant expiresAt = Instant.now().plus(Duration.ofMinutes(inventoryProperties.reservationTtlMinutes()));
        inventory.reholdReleased(orderId, expiresAt);
        inventory.consume(orderId);
        payments.markPaymentApproved(orderId, payment.providerPaymentId(), payment.method());
        payments.insertFulfillments(orderId);
        repository.updateOrderStatus(orderId, "PAID");
        return repository.read(orderId).orElseThrow(OrderPaymentTransactionService::missing);
    }

    /** Registra el pago aprobado y la solicitud del reembolso idempotente conservando el pedido EXPIRED. */
    @Transactional
    public void beginRefund(UUID orderId, PaymentProvider.Payment payment, String idempotencyKey) {
        payments.markPaymentApproved(orderId, payment.providerPaymentId(), payment.method());
        payments.requestRefund(orderId, idempotencyKey);
        payments.setRefundReason(orderId, "LATE_PAYMENT_NO_STOCK");
    }

    @Transactional
    public void confirmRefund(UUID orderId, String providerRefundId) {
        payments.confirmRefund(orderId, providerRefundId);
        payments.resolveOperationalAlert(orderId, "LATE_PAYMENT_REFUND");
    }

    @Transactional
    public void failRefund(UUID orderId, String errorCode) {
        payments.markRefundError(orderId, errorCode);
        payments.openRefundAlert(orderId, errorCode);
    }

    @Transactional
    public void rejectRefund(UUID orderId, String errorCode) {
        payments.rejectRefund(orderId, errorCode);
        payments.openRefundAlert(orderId, errorCode);
    }

    @Transactional
    public void retryRefund(UUID orderId) {
        payments.retryRefund(orderId);
    }

    @Transactional
    public void alertPaymentAmountMismatch(UUID orderId, String expected, String actual, String providerPaymentId) {
        payments.openPaymentAmountMismatchAlert(orderId, expected, actual, providerPaymentId);
    }

    @Transactional
    public void resolvePaymentAmountMismatch(UUID orderId) {
        payments.resolveOperationalAlert(orderId, "PAYMENT_AMOUNT_MISMATCH");
    }

    private static ApiException invalidState() {
        return new ApiException(ErrorCode.INVALID_ORDER_STATE, HttpStatus.CONFLICT,
                "El pedido no admite esta transición de pago.");
    }

    private static ApiException missing() {
        return new ApiException(ErrorCode.ORDER_NOT_FOUND, HttpStatus.NOT_FOUND, "No se encontró el pedido.");
    }
}
