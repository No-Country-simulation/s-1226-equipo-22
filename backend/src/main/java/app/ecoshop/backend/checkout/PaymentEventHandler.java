package app.ecoshop.backend.checkout;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.payment.PaymentProvider;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Manejador idempotente de pagos verificados (§10.4–10.5). La sincronización y el futuro webhook
 * entregan aquí un pago consultado directamente al proveedor para compartir validaciones y transiciones.
 */
@Service
public class PaymentEventHandler {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventHandler.class);
    private static final String REFUND_KEY_PREFIX = "late-payment-no-stock:";

    private final CheckoutRepository repository;
    private final OrderPaymentRepository payments;
    private final OrderPaymentTransactionService transactions;
    private final PaymentProvider provider;
    private final OrderProperties properties;

    public PaymentEventHandler(CheckoutRepository repository, OrderPaymentRepository payments,
            OrderPaymentTransactionService transactions, PaymentProvider provider, OrderProperties properties) {
        this.repository = repository;
        this.payments = payments;
        this.transactions = transactions;
        this.provider = provider;
        this.properties = properties;
    }

    /** Aplica un pago ya consultado y verificado con el proveedor. Es el único punto de entrada de transiciones. */
    public CheckoutModels.Response handleVerified(UUID orderId, PaymentProvider.Payment payment) {
        OrderPaymentRepository.OrderSnapshot order = payments.find(orderId)
                .orElseThrow(PaymentEventHandler::missing);
        if (!"approved".equalsIgnoreCase(payment.providerStatus())) {
            return read(orderId);
        }
        if (!amountMatches(order, payment)) {
            transactions.alertPaymentAmountMismatch(orderId, order.total().toPlainString(),
                    payment.amount(), payment.providerPaymentId());
            log.error("Pago aprobado con importe inconsistente para el pedido {}", orderId);
            return read(orderId);
        }
        transactions.resolvePaymentAmountMismatch(orderId);
        if (isTerminal(order.status())) {
            return read(orderId);
        }
        if ("PENDING_PAYMENT".equals(order.status())) {
            return transactions.markPaid(orderId, payment);
        }
        if (!"EXPIRED".equals(order.status()) || !withinLatePaymentWindow(order)) {
            return read(orderId);
        }
        try {
            return transactions.reholdAndPay(orderId, payment);
        } catch (ApiException ex) {
            if (ex.code() != ErrorCode.INSUFFICIENT_STOCK) {
                throw ex;
            }
            log.warn("Pago tardío sin stock para el pedido {}; se solicita reembolso automático", orderId);
            refundLatePayment(orderId, payment);
            return read(orderId);
        }
    }

    private boolean amountMatches(OrderPaymentRepository.OrderSnapshot order, PaymentProvider.Payment payment) {
        try {
            return new BigDecimal(payment.amount()).compareTo(order.total()) == 0;
        } catch (NumberFormatException | NullPointerException ex) {
            return false;
        }
    }

    private void refundLatePayment(UUID orderId, PaymentProvider.Payment payment) {
        var existing = payments.refundOperation(orderId);
        if (existing.isPresent() && "CONFIRMED".equals(existing.get().status())) {
            return;
        }
        String key = REFUND_KEY_PREFIX + orderId;
        if (existing.isEmpty()) {
            transactions.beginRefund(orderId, payment, key);
        } else if ("FAILED".equals(existing.get().status())) {
            transactions.retryRefund(orderId);
        }
        try {
            var result = provider.refund(new PaymentProvider.RefundRequest(
                    payment.providerPaymentId(), payment.amount(), key));
            if ("approved".equalsIgnoreCase(result.providerStatus())) {
                transactions.confirmRefund(orderId, result.providerRefundId());
                log.warn("Reembolso por pago tardío sin stock confirmado para el pedido {}", orderId);
            } else if ("rejected".equalsIgnoreCase(result.providerStatus())) {
                transactions.rejectRefund(orderId, "PROVIDER_REFUND_REJECTED");
                log.error("El proveedor rechazó el reembolso por pago tardío sin stock del pedido {}", orderId);
            } else {
                transactions.failRefund(orderId, "PROVIDER_REFUND_" + result.providerStatus());
                log.warn("El reembolso por pago tardío sin stock sigue sin confirmar para el pedido {}: {}",
                        orderId, result.providerStatus());
            }
        } catch (RuntimeException ex) {
            log.error("No se pudo confirmar el reembolso por pago tardío sin stock del pedido {}", orderId, ex);
            transactions.failRefund(orderId, ErrorCode.PAYMENT_PROVIDER_ERROR.name());
        }
    }

    private boolean withinLatePaymentWindow(OrderPaymentRepository.OrderSnapshot order) {
        Instant anchor = order.expiredAt() != null ? order.expiredAt() : order.createdAt();
        return anchor != null && anchor.isAfter(Instant.now().minus(Duration.ofDays(properties.latePaymentWindowDays())));
    }

    private CheckoutModels.Response read(UUID orderId) {
        return repository.read(orderId).orElseThrow(PaymentEventHandler::missing);
    }

    private static boolean isTerminal(String status) {
        return "PAID".equals(status) || "CANCELLED".equals(status) || "REFUNDED".equals(status);
    }

    private static ApiException missing() {
        return new ApiException(ErrorCode.ORDER_NOT_FOUND, org.springframework.http.HttpStatus.NOT_FOUND,
                "No se encontró el pedido.");
    }
}
