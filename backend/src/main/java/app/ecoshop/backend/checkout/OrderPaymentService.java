package app.ecoshop.backend.checkout;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.security.CurrentUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Verificación del pago de un pedido contra Mercado Pago (ARCHITECTURE §7.2, §10.4, §10.5).
 *
 * <p>Un pago aprobado lleva el pedido de {@code PENDING_PAYMENT} a {@code PAID} consumiendo el stock
 * reservado. Sobre un pedido {@code EXPIRED} ejecuta la protección de pago tardío: intenta reservar de
 * nuevo el inventario y, si no alcanza, solicita un reembolso idempotente ({@code LATE_PAYMENT_NO_STOCK})
 * conservando el pedido {@code EXPIRED} sin marcar como pagado. El webhook y la conciliación periódica
 * quedan para #19; este endpoint reutiliza el mismo manejador bajo demanda.
 */
@Service
public class OrderPaymentService {

    private static final Logger log = LoggerFactory.getLogger(OrderPaymentService.class);
    private static final String REFUND_KEY_PREFIX = "late-payment-no-stock:";

    private final CheckoutRepository repository;
    private final OrderPaymentRepository payments;
    private final OrderPaymentTransactionService transactions;
    private final UserService userService;
    private final PaymentProvider provider;
    private final OrderProperties properties;
    private final OrderSyncRateLimiter limiter;

    public OrderPaymentService(CheckoutRepository repository, OrderPaymentRepository payments,
            OrderPaymentTransactionService transactions, UserService userService, PaymentProvider provider,
            OrderProperties properties, OrderSyncRateLimiter limiter) {
        this.repository = repository;
        this.payments = payments;
        this.transactions = transactions;
        this.userService = userService;
        this.provider = provider;
        this.properties = properties;
        this.limiter = limiter;
    }

    public CheckoutModels.Response sync(UUID orderId, CurrentUser currentUser) {
        User user = userService.ensureProfile(currentUser);
        limiter.check(user.id());
        OrderPaymentRepository.OrderSnapshot order = payments.find(orderId).orElseThrow(OrderPaymentService::notFound);
        if (!order.userId().equals(user.id())) {
            throw notFound();
        }
        if (isTerminal(order.status())) {
            return read(orderId);
        }
        PaymentProvider.Payment approved = approvedPayment(orderId);
        if (approved == null) {
            return read(orderId);
        }
        if ("PENDING_PAYMENT".equals(order.status())) {
            return transactions.markPaid(orderId, approved);
        }
        if (!withinLatePaymentWindow(order)) {
            log.info("Pago aprobado fuera de la ventana de pago tardío para el pedido {}", orderId);
            return read(orderId);
        }
        try {
            return transactions.reholdAndPay(orderId, approved);
        } catch (ApiException ex) {
            if (ex.code() != ErrorCode.INSUFFICIENT_STOCK) {
                throw ex;
            }
            log.warn("Pago tardío sin stock para el pedido {}; se solicita reembolso automático", orderId);
            refundLatePayment(orderId, approved);
            return read(orderId);
        }
    }

    private PaymentProvider.Payment approvedPayment(UUID orderId) {
        List<PaymentProvider.Payment> found = provider.findPayments(orderId.toString());
        return found.stream()
                .filter(payment -> "approved".equalsIgnoreCase(payment.providerStatus()))
                .findFirst().orElse(null);
    }

    /**
     * El reembolso es idempotente: una operación confirmada no se repite y una fallida se reintenta.
     * Si el proveedor no confirma, la operación queda en {@code REQUESTED} para la siguiente verificación.
     */
    private void refundLatePayment(UUID orderId, PaymentProvider.Payment payment) {
        var existing = payments.refundOperation(orderId);
        if (existing.isPresent() && "CONFIRMED".equals(existing.get().status())) {
            return;
        }
        String key = REFUND_KEY_PREFIX + orderId;
        if (existing.isEmpty()) {
            transactions.beginRefund(orderId, payment, key);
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
        if (anchor == null) {
            return false;
        }
        return anchor.isAfter(Instant.now().minus(Duration.ofDays(properties.latePaymentWindowDays())));
    }

    private CheckoutModels.Response read(UUID orderId) {
        return repository.read(orderId).orElseThrow(OrderPaymentService::notFound);
    }

    private static boolean isTerminal(String status) {
        return "PAID".equals(status) || "CANCELLED".equals(status) || "REFUNDED".equals(status);
    }

    private static ApiException notFound() {
        return new ApiException(ErrorCode.ORDER_NOT_FOUND, HttpStatus.NOT_FOUND, "No se encontró el pedido.");
    }
}
