package app.ecoshop.backend.checkout;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Endpoint de sincronización bajo demanda; las reglas de pagos verificados viven en {@link PaymentEventHandler}. */
@Service
public class OrderPaymentService {

    private final CheckoutRepository repository;
    private final OrderPaymentRepository payments;
    private final UserService userService;
    private final PaymentProvider provider;
    private final OrderSyncRateLimiter limiter;
    private final PaymentEventHandler paymentEvents;

    public OrderPaymentService(CheckoutRepository repository, OrderPaymentRepository payments,
            UserService userService, PaymentProvider provider, OrderSyncRateLimiter limiter,
            PaymentEventHandler paymentEvents) {
        this.repository = repository;
        this.payments = payments;
        this.userService = userService;
        this.provider = provider;
        this.limiter = limiter;
        this.paymentEvents = paymentEvents;
    }

    public CheckoutModels.Response sync(UUID orderId, CurrentUser currentUser) {
        User user = userService.ensureProfile(currentUser);
        limiter.check(user.id());
        OrderPaymentRepository.OrderSnapshot order = payments.find(orderId)
                .orElseThrow(OrderPaymentService::notFound);
        if (!order.userId().equals(user.id())) {
            throw notFound();
        }
        if ("PAID".equals(order.status()) || "CANCELLED".equals(order.status())
                || "REFUNDED".equals(order.status())) {
            return read(orderId);
        }
        return provider.findPayments(orderId.toString()).stream()
                .filter(payment -> "approved".equalsIgnoreCase(payment.providerStatus()))
                .findFirst()
                .map(payment -> paymentEvents.handleVerified(orderId, payment))
                .orElseGet(() -> read(orderId));
    }

    /** Historial del cliente autenticado, con cada pedido en su representación canónica. */
    public List<CheckoutModels.Response> list(CurrentUser currentUser) {
        return list(currentUser, 0, 20);
    }

    public List<CheckoutModels.Response> list(CurrentUser currentUser, int page, int size) {
        var user = userService.findProfile(currentUser);
        if (user.isEmpty()) {
            return List.of();
        }
        int safeSize = Math.clamp(size, 1, 100);
        int safePage = Math.max(page, 0);
        return repository.readAllForUser(user.get().id(), safeSize, (long) safePage * safeSize);
    }

    /** Detalle del pedido solo para su propietario; los pedidos ajenos son indistinguibles de inexistentes. */
    public CheckoutModels.Response get(UUID orderId, CurrentUser currentUser) {
        User user = userService.getProfile(currentUser);
        return repository.readForUser(orderId, user.id()).orElseThrow(OrderPaymentService::notFound);
    }

    private CheckoutModels.Response read(UUID orderId) {
        return repository.read(orderId).orElseThrow(OrderPaymentService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(ErrorCode.ORDER_NOT_FOUND, HttpStatus.NOT_FOUND, "No se encontró el pedido.");
    }
}
