package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.payment.MercadoPagoAdapter;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Confirmación de pago y protección de pagos tardíos contra PostgreSQL (ARCHITECTURE §7.2, §10.4, §10.5):
 * un pago aprobado lleva el pedido a {@code PAID} consumiendo el stock reservado y creando las entregas;
 * sobre un pedido {@code EXPIRED} se intenta reservar de nuevo el inventario y, si no alcanza, se
 * solicita un reembolso idempotente conservando el pedido {@code EXPIRED}. El proveedor de pagos se
 * sustituye por un mock para no depender de la red y el límite de verificaciones se desactiva.
 */
@SpringBootTest(properties = {
        "ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN", "ecoshop.payment.access-token=TEST-TOKEN"})
@Testcontainers(disabledWithoutDocker = true)
class OrderPaymentIntegrationTest {

    private static final String SUBJECT = "auth|order-payment";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    JdbcTemplate db;
    @Autowired
    CheckoutService checkout;
    @Autowired
    OrderPaymentService orderPayments;
    @Autowired
    PaymentEventHandler paymentEvents;
    @Autowired
    PaymentWebhookTransactionService webhookTransactions;

    @MockitoBean
    MercadoPagoAdapter provider;
    @MockitoBean
    OrderSyncRateLimiter limiter;

    private final CurrentUser buyer = new CurrentUser(SUBJECT, "buyer@example.invalid", true);
    private UUID brand;
    private UUID product;
    private UUID sku;
    private UUID address;

    @BeforeEach
    void seed() {
        db.execute("truncate payment_operational_alerts, refund_operations, order_fulfillments, provider_events, idempotency_keys, "
                + "payments, stock_reservations, order_items, orders, product_prices, product_skus, products, "
                + "categories, brands, shipping_rates, addresses, users cascade");
        UUID category = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        brand = UUID.randomUUID();
        product = UUID.randomUUID();
        sku = UUID.randomUUID();
        address = UUID.randomUUID();
        db.update("INSERT INTO brands(id,slug,name,status) VALUES (?, 'order-payment-brand', 'Marca', 'ACTIVE')",
                brand);
        db.update("INSERT INTO categories(id,slug,name) VALUES (?, 'order-payment-category', 'Categoría')",
                category);
        db.update("INSERT INTO products(id,brand_id,category_id,slug,name,status) "
                + "VALUES (?, ?, ?, 'order-payment-product', 'Producto', 'ACTIVE')", product, brand, category);
        db.update("INSERT INTO product_skus(id,product_id,sku_code,stock_on_hand,stock_reserved) "
                + "VALUES (?, ?, 'ORDER-PAYMENT-1', 10, 0)", sku, product);
        db.update("INSERT INTO product_prices(id,sku_id,country,currency,amount) VALUES (?, ?, 'MX', 'MXN', 349)",
                UUID.randomUUID(), sku);
        db.update("INSERT INTO shipping_rates(id,brand_id,country,amount) VALUES (?, ?, 'MX', 80)",
                UUID.randomUUID(), brand);
        db.update("INSERT INTO users(id,auth_subject,email) VALUES (?, ?, 'buyer@example.invalid')", user, SUBJECT);
        db.update("INSERT INTO addresses(id,user_id,country,recipient_name,line1,city,state_region,postal_code,phone) "
                + "VALUES (?, ?, 'MX', 'Buyer', 'Calle 1', 'Ciudad', 'Estado', '00000', '5555555555')", address, user);
    }

    private CheckoutModels.Request request() {
        return new CheckoutModels.Request("MX", List.of(new CheckoutModels.Line(sku, 2)), address, "MERCADO_PAGO",
                List.of(new CheckoutModels.ExpectedLine(sku, 2, "349.00", "698.00")), "80.00",
                new CheckoutModels.ExpectedTotal("778.00", "MXN"));
    }

    private UUID createPendingOrder() {
        return createPendingOrder("key-1");
    }

    private UUID createPendingOrder(String key) {
        when(provider.createCheckout(any()))
                .thenReturn(new PaymentProvider.CheckoutResult("pref-1", "https://mp.example/pay"));
        return checkout.confirm(key, request(), buyer).id();
    }

    private void approveProviderPayment(UUID orderId) {
        when(provider.findPayments(orderId.toString()))
                .thenReturn(List.of(new PaymentProvider.Payment("pay-1", "approved", "credit_card", "778.00")));
    }

    /** Simula el vencimiento de la reserva: el pedido pasa a EXPIRED y el stock reservado se libera. */
    private void expireOrder(UUID orderId) {
        db.update("UPDATE stock_reservations SET status = 'RELEASED' WHERE order_id = ?", orderId);
        db.update("UPDATE product_skus SET stock_reserved = stock_reserved - 2 WHERE id = ?", sku);
        db.update("UPDATE orders SET status = 'EXPIRED', expired_at = now() WHERE id = ?", orderId);
    }

    private long count(String table) {
        return db.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    @Test
    void marksAPendingPaymentOrderAsPaidConsumingStockAndCreatingFulfillments() {
        UUID orderId = createPendingOrder();
        approveProviderPayment(orderId);

        var response = orderPayments.sync(orderId, buyer);

        assertThat(response.status()).isEqualTo("PAID");
        assertThat(response.payment().status()).isEqualTo("APPROVED");
        assertThat(response.payment().method()).isEqualTo("credit_card");
        assertThat(response.fulfillments()).hasSize(1);
        assertThat(response.fulfillments().get(0).shippingCost()).isEqualTo("80.00");

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("PAID");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(8);
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
        assertThat(db.queryForObject("SELECT status FROM stock_reservations WHERE order_id = ?", String.class,
                orderId)).isEqualTo("CONSUMED");
        assertThat(db.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId))
                .isEqualTo("APPROVED");
        assertThat(count("order_fulfillments")).isEqualTo(1);
    }

    @Test
    void listsAndReadsOnlyTheCurrentCustomersCanonicalOrderSnapshots() {
        UUID orderId = createPendingOrder();
        approveProviderPayment(orderId);
        orderPayments.sync(orderId, buyer);

        var orders = orderPayments.list(buyer);
        assertThat(orders).hasSize(1);
        var order = orderPayments.get(orderId, buyer);
        assertThat(order.status()).isEqualTo("PAID");
        assertThat(order.country()).isEqualTo("MX");
        assertThat(order.currency()).isEqualTo("MXN");
        assertThat(order.items()).singleElement().satisfies(item -> {
            assertThat(item.name()).isEqualTo("Producto");
            assertThat(item.quantity()).isEqualTo(2);
            assertThat(item.unitPrice()).isEqualTo("349.00");
            assertThat(item.lineTotal()).isEqualTo("698.00");
        });
        assertThat(order.payment().status()).isEqualTo("APPROVED");
        assertThat(order.payment().redirectUrl()).isNull();
        assertThat(order.fulfillments()).singleElement().satisfies(fulfillment -> {
            assertThat(fulfillment.brandId()).isEqualTo(brand);
            assertThat(fulfillment.status()).isEqualTo("PENDING");
            assertThat(fulfillment.shippingCost()).isEqualTo("80.00");
        });
        assertThat(order.impactSummary().factorSetVersion()).isNull();

        String otherSubject = "auth|another-customer";
        db.update("INSERT INTO users(id, auth_subject, email) VALUES (?, ?, 'another@example.invalid')",
                UUID.randomUUID(), otherSubject);
        var otherBuyer = new CurrentUser(otherSubject, "another@example.invalid", true);
        assertThat(orderPayments.list(otherBuyer)).isEmpty();
        assertThatThrownBy(() -> orderPayments.get(orderId, otherBuyer))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.ORDER_NOT_FOUND));
    }

    @Test
    void returnsAnEmptyHistoryWhenAuthenticatedCustomerHasNoLocalProfile() {
        var customerWithoutProfile = new CurrentUser("auth|no-local-profile", "new@example.invalid", true);

        assertThat(orderPayments.list(customerWithoutProfile)).isEmpty();
        assertThat(db.queryForObject("SELECT count(*) FROM users WHERE auth_subject = ?", Integer.class,
                customerWithoutProfile.subject())).isZero();
    }

    @Test
    void listsOrdersByCreationTimeAndIdDescendingAndPaginatesResults() {
        UUID firstOrder = createPendingOrder("history-1");
        UUID secondOrder = createPendingOrder("history-2");
        Instant sameCreatedAt = Instant.parse("2026-12-30T12:00:00Z");
        db.update("UPDATE orders SET created_at = ? WHERE id IN (?, ?)",
                java.sql.Timestamp.from(sameCreatedAt), firstOrder, secondOrder);

        var firstPage = orderPayments.list(buyer, 0, 1);
        var secondPage = orderPayments.list(buyer, 1, 1);
        var fullHistory = orderPayments.list(buyer, 0, 20);

        assertThat(fullHistory).extracting(CheckoutModels.Response::id)
                .containsExactly(secondOrder, firstOrder);
        assertThat(firstPage).extracting(CheckoutModels.Response::id).containsExactly(secondOrder);
        assertThat(secondPage).extracting(CheckoutModels.Response::id).containsExactly(firstOrder);
    }

    @Test
    void sharedVerifiedPaymentHandlerAppliesTheSameIdempotentTransitionAsSync() {
        UUID orderId = createPendingOrder();

        var response = paymentEvents.handleVerified(orderId,
                new PaymentProvider.Payment("pay-direct", "approved", "credit_card", "778.00"));

        assertThat(response.status()).isEqualTo("PAID");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(8);
        assertThat(count("order_fulfillments")).isEqualTo(1);
        assertThat(paymentEvents.handleVerified(orderId,
                new PaymentProvider.Payment("pay-direct", "approved", "credit_card", "778.00")).status())
                .isEqualTo("PAID");
        assertThat(count("order_fulfillments")).isEqualTo(1);
    }

    @Test
    void webhookEventIsDeduplicatedAtomicallyWithOrderAndStockEffects() {
        UUID orderId = createPendingOrder();
        var payment = new PaymentProvider.Payment("webhook-pay-1", "approved", "CREDIT_CARD", "778.00",
                orderId.toString(), Instant.parse("2026-12-30T12:00:00Z"));

        webhookTransactions.process(payment);
        webhookTransactions.process(payment);

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("PAID");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(8);
        assertThat(count("order_fulfillments")).isEqualTo(1);
        assertThat(count("provider_events")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("PROCESSED");
    }

    @Test
    void webhookForUnknownOrderIsPersistedWithoutChangingInventory() {
        var payment = new PaymentProvider.Payment("unknown-order-pay", "approved", "CREDIT_CARD", "778.00",
                UUID.randomUUID().toString(), Instant.parse("2026-12-30T12:00:00Z"));

        webhookTransactions.process(payment);

        assertThat(count("provider_events")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("IGNORED_UNKNOWN_ORDER");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(10);
        assertThat(count("order_fulfillments")).isZero();
    }

    @Test
    void lateApprovedWebhookReholdsAvailableStockAndPaysTheExpiredOrder() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        var payment = new PaymentProvider.Payment("late-webhook-pay", "approved", "CREDIT_CARD", "778.00",
                orderId.toString(), Instant.now());

        webhookTransactions.process(payment);

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("PAID");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(8);
        assertThat(count("order_fulfillments")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("PROCESSED");
    }

    @Test
    void lateApprovedWebhookWithoutStockRefundsAndPersistsTheFinalEventResult() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        when(provider.refund(any())).thenReturn(new PaymentProvider.RefundResult("late-refund", "approved"));
        var payment = new PaymentProvider.Payment("late-webhook-no-stock", "approved", "CREDIT_CARD", "778.00",
                orderId.toString(), Instant.now());

        webhookTransactions.process(payment);

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("EXPIRED");
        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId))
                .isEqualTo("REFUNDED");
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("PROCESSED");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
    }

    @Test
    void webhookReplayRetriesUnconfirmedRefundAndResolvesItsAlert() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        when(provider.refund(any())).thenThrow(new RuntimeException("provider unavailable"))
                .thenReturn(new PaymentProvider.RefundResult("late-refund-retry", "approved"));
        var payment = new PaymentProvider.Payment("late-webhook-refund-retry", "approved", "CREDIT_CARD", "778.00",
                orderId.toString(), Instant.now());

        webhookTransactions.process(payment);

        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("REQUESTED");
        assertThat(db.queryForObject("SELECT status FROM payment_operational_alerts WHERE order_id = ? "
                + "AND alert_type = 'LATE_PAYMENT_REFUND'", String.class, orderId)).isEqualTo("OPEN");
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("RETRYABLE_REFUND");

        webhookTransactions.process(payment);

        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("SELECT status FROM payment_operational_alerts WHERE order_id = ? "
                + "AND alert_type = 'LATE_PAYMENT_REFUND'", String.class, orderId)).isEqualTo("RESOLVED");
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("PROCESSED");
        ArgumentCaptor<PaymentProvider.RefundRequest> requests = ArgumentCaptor.forClass(PaymentProvider.RefundRequest.class);
        verify(provider, times(2)).refund(requests.capture());
        assertThat(requests.getAllValues()).extracting(PaymentProvider.RefundRequest::idempotencyKey)
                .containsOnly("late-payment-no-stock:" + orderId);
    }

    @Test
    void outOfOrderWebhookStatusesCannotRegressAPaidOrder() {
        UUID orderId = createPendingOrder();
        webhookTransactions.process(new PaymentProvider.Payment("ordered-webhook-pay", "pending", "CREDIT_CARD",
                "778.00", orderId.toString(), Instant.now()));
        webhookTransactions.process(new PaymentProvider.Payment("ordered-webhook-pay", "approved", "CREDIT_CARD",
                "778.00", orderId.toString(), Instant.now().plusSeconds(1)));
        webhookTransactions.process(new PaymentProvider.Payment("ordered-webhook-pay", "pending", "CREDIT_CARD",
                "778.00", orderId.toString(), Instant.now().plusSeconds(2)));

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId)).isEqualTo("PAID");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(8);
        assertThat(count("order_fulfillments")).isEqualTo(1);
        assertThat(count("provider_events")).isEqualTo(3);
    }

    @Test
    void concurrentApprovedWebhookDuplicatesApplyEffectsOnlyOnce() throws Exception {
        UUID orderId = createPendingOrder();
        Instant updatedAt = Instant.now();
        var first = new PaymentProvider.Payment("concurrent-webhook-pay", "approved", "CREDIT_CARD", "778.00",
                orderId.toString(), updatedAt);
        var duplicate = new PaymentProvider.Payment("concurrent-webhook-pay", "approved", "CREDIT_CARD", "778.00",
                orderId.toString(), updatedAt);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var one = executor.submit(() -> {
                ready.countDown();
                start.await();
                webhookTransactions.process(first);
                return null;
            });
            var two = executor.submit(() -> {
                ready.countDown();
                start.await();
                webhookTransactions.process(duplicate);
                return null;
            });
            ready.await();
            start.countDown();
            one.get();
            two.get();
        }

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId)).isEqualTo("PAID");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(8);
        assertThat(count("order_fulfillments")).isEqualTo(1);
        assertThat(count("provider_events")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("PROCESSED");
    }

    @Test
    void concurrentLatePaymentWebhooksWithoutStockShareOneIdempotentRefundOperation() throws Exception {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        when(provider.refund(any())).thenReturn(new PaymentProvider.RefundResult("late-concurrent-refund", "approved"));
        Instant updatedAt = Instant.now();
        var first = new PaymentProvider.Payment("concurrent-late-webhook-pay", "approved", "CREDIT_CARD", "778.00",
                orderId.toString(), updatedAt);
        var duplicate = new PaymentProvider.Payment("concurrent-late-webhook-pay", "approved", "CREDIT_CARD",
                "778.00", orderId.toString(), updatedAt);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var one = executor.submit(() -> {
                ready.countDown();
                start.await();
                webhookTransactions.process(first);
                return null;
            });
            var two = executor.submit(() -> {
                ready.countDown();
                start.await();
                webhookTransactions.process(duplicate);
                return null;
            });
            ready.await();
            start.countDown();
            one.get();
            two.get();
        }

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("EXPIRED");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("CONFIRMED");
        assertThat(count("refund_operations")).isEqualTo(1);
        assertThat(count("payment_operational_alerts")).isEqualTo(0);
        assertThat(count("provider_events")).isEqualTo(1);
        ArgumentCaptor<PaymentProvider.RefundRequest> requests = ArgumentCaptor.forClass(PaymentProvider.RefundRequest.class);
        verify(provider, atLeastOnce()).refund(requests.capture());
        assertThat(requests.getAllValues()).extracting(PaymentProvider.RefundRequest::idempotencyKey)
                .containsOnly("late-payment-no-stock:" + orderId);
    }

    @Test
    void rejectedRefundIsFinalForWebhookReplayButCanBeRecoveredByExplicitSync() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        when(provider.refund(any())).thenReturn(new PaymentProvider.RefundResult("late-refund-rejected", "rejected"))
                .thenReturn(new PaymentProvider.RefundResult("late-refund-recovered", "approved"));
        approveProviderPayment(orderId);
        var payment = new PaymentProvider.Payment("late-webhook-refund-rejected", "approved", "CREDIT_CARD",
                "778.00", orderId.toString(), Instant.now());

        webhookTransactions.process(payment);

        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("FAILED");
        assertThat(db.queryForObject("SELECT processing_result FROM provider_events", String.class))
                .isEqualTo("PROCESSED");

        webhookTransactions.process(payment);
        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("FAILED");
        verify(provider, times(1)).refund(any());

        orderPayments.sync(orderId, buyer);

        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("EXPIRED");
        assertThat(db.queryForObject("SELECT attempts FROM refund_operations WHERE order_id = ?", Integer.class, orderId))
                .isEqualTo(3);
        verify(provider, times(2)).refund(any());
    }

    @Test
    void approvedPaymentWithLowerAmountDoesNotConsumeStockAndRaisesDurableAlert() {
        assertPaymentAmountMismatchDoesNotPay("777.99");
    }

    @Test
    void approvedPaymentWithHigherAmountDoesNotConsumeStockAndRaisesDurableAlert() {
        assertPaymentAmountMismatchDoesNotPay("778.01");
    }

    private void assertPaymentAmountMismatchDoesNotPay(String amount) {
        UUID orderId = createPendingOrder();
        when(provider.findPayments(orderId.toString())).thenReturn(List.of(
                new PaymentProvider.Payment("pay-mismatch", "approved", "credit_card", amount)));

        var response = orderPayments.sync(orderId, buyer);

        assertThat(response.status()).isEqualTo("PENDING_PAYMENT");
        assertThat(db.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId))
                .isEqualTo("PENDING");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(10);
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(2);
        assertThat(count("order_fulfillments")).isZero();
        assertThat(db.queryForObject("""
                SELECT status || ':' || (details->>'provider_amount')
                FROM payment_operational_alerts
                WHERE order_id = ? AND alert_type = 'PAYMENT_AMOUNT_MISMATCH'
                """, String.class, orderId)).isEqualTo("OPEN:" + amount);
    }

    @Test
    void reactivatesAnExpiredOrderWhenStockIsAvailable() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        approveProviderPayment(orderId);

        var response = orderPayments.sync(orderId, buyer);

        assertThat(response.status()).isEqualTo("PAID");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(8);
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
        assertThat(db.queryForObject("SELECT status FROM stock_reservations WHERE order_id = ?", String.class,
                orderId)).isEqualTo("CONSUMED");
        assertThat(count("order_fulfillments")).isEqualTo(1);
        assertThat(count("refund_operations")).isZero();
    }

    @Test
    void refundsIdempotentlyWhenALatePaymentHasNoStock() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        approveProviderPayment(orderId);
        when(provider.refund(any()))
                .thenReturn(new PaymentProvider.RefundResult("ref-1", "approved"));

        var response = orderPayments.sync(orderId, buyer);

        assertThat(response.status()).isEqualTo("EXPIRED");
        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("EXPIRED");
        assertThat(db.queryForObject("SELECT refund_reason FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("LATE_PAYMENT_NO_STOCK");
        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class,
                orderId)).isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("SELECT provider_refund_id FROM refund_operations WHERE order_id = ?",
                String.class, orderId)).isEqualTo("ref-1");
        assertThat(db.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId))
                .isEqualTo("REFUNDED");
        assertThat(db.queryForObject("SELECT stock_on_hand FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
        assertThat(count("order_fulfillments")).isZero();

        // Una segunda verificación no repite el reembolso ni cambia el pedido.
        var replay = orderPayments.sync(orderId, buyer);

        assertThat(replay.status()).isEqualTo("EXPIRED");
        assertThat(count("refund_operations")).isEqualTo(1);
        verify(provider, times(1)).refund(any());
    }

    @Test
    void keepsAnInProcessRefundRequestedAndDoesNotMarkThePaymentRefunded() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        approveProviderPayment(orderId);
        when(provider.refund(any())).thenReturn(new PaymentProvider.RefundResult("ref-pending", "in_process"));

        orderPayments.sync(orderId, buyer);

        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("REQUESTED");
        assertThat(db.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId))
                .isEqualTo("APPROVED");
        assertThat(db.queryForObject("SELECT attempts FROM refund_operations WHERE order_id = ?", Integer.class, orderId))
                .isEqualTo(2);
    }

    @Test
    void recordsARejectedRefundAsFailedWithoutMarkingThePaymentRefunded() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        approveProviderPayment(orderId);
        when(provider.refund(any())).thenReturn(new PaymentProvider.RefundResult("ref-rejected", "rejected"));

        orderPayments.sync(orderId, buyer);

        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("FAILED");
        assertThat(db.queryForObject("SELECT last_error_code FROM refund_operations WHERE order_id = ?", String.class,
                orderId)).isEqualTo("PROVIDER_REFUND_REJECTED");
        assertThat(db.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId))
                .isEqualTo("APPROVED");
    }

    @Test
    void failedRefundCreatesDurableAlertAndRetryUsesTheSameIdempotencyKey() {
        UUID orderId = createPendingOrder();
        expireOrder(orderId);
        db.update("UPDATE product_skus SET stock_on_hand = 0 WHERE id = ?", sku);
        approveProviderPayment(orderId);
        when(provider.refund(any()))
                .thenThrow(new RuntimeException("provider unavailable"))
                .thenReturn(new PaymentProvider.RefundResult("ref-recovered", "approved"));

        orderPayments.sync(orderId, buyer);

        assertThat(db.queryForObject("SELECT status FROM payment_operational_alerts WHERE order_id = ? "
                + "AND alert_type = 'LATE_PAYMENT_REFUND'", String.class, orderId)).isEqualTo("OPEN");
        assertThat(db.queryForObject("SELECT status FROM refund_operations WHERE order_id = ?", String.class, orderId))
                .isEqualTo("REQUESTED");

        orderPayments.sync(orderId, buyer);

        assertThat(db.queryForObject("SELECT status FROM payment_operational_alerts WHERE order_id = ? "
                + "AND alert_type = 'LATE_PAYMENT_REFUND'", String.class, orderId)).isEqualTo("RESOLVED");
        assertThat(db.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId))
                .isEqualTo("REFUNDED");
        ArgumentCaptor<PaymentProvider.RefundRequest> requests = ArgumentCaptor.forClass(PaymentProvider.RefundRequest.class);
        verify(provider, times(2)).refund(requests.capture());
        assertThat(requests.getAllValues()).extracting(PaymentProvider.RefundRequest::idempotencyKey)
                .containsOnly("late-payment-no-stock:" + orderId);
    }

    @Test
    void replayingTheSyncOnAPaidOrderDoesNotRepeatEffects() {
        UUID orderId = createPendingOrder();
        approveProviderPayment(orderId);

        orderPayments.sync(orderId, buyer);
        var replay = orderPayments.sync(orderId, buyer);

        assertThat(replay.status()).isEqualTo("PAID");
        assertThat(count("order_fulfillments")).isEqualTo(1);
        assertThat(count("refund_operations")).isZero();
        verify(provider, times(1)).findPayments(orderId.toString());
    }
}
