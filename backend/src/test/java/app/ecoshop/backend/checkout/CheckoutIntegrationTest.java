package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.payment.MercadoPagoAdapter;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.payment.PaymentProviderException;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Checkout real contra PostgreSQL (ARCHITECTURE §18.3): crea el pedido y la reserva en la primera
 * transacción, persiste la preferencia en la segunda y compensa cuando el proveedor falla. El
 * proveedor de pagos se sustituye por un mock para no depender de la red.
 */
@SpringBootTest(properties = {
        "ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN", "ecoshop.payment.access-token=TEST-TOKEN"})
@Testcontainers(disabledWithoutDocker = true)
class CheckoutIntegrationTest {

    private static final String SUBJECT = "auth|checkout";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    JdbcTemplate db;
    @Autowired
    CheckoutService checkout;
    @Autowired
    CheckoutTransactionService transactions;

    @MockitoBean
    MercadoPagoAdapter provider;

    private final CurrentUser buyer = new CurrentUser(SUBJECT, "buyer@example.invalid", true);
    private UUID brand;
    private UUID product;
    private UUID sku;
    private UUID address;

    @BeforeEach
    void seed() {
        db.execute("truncate idempotency_keys, payments, stock_reservations, order_items, orders, "
                + "product_prices, product_skus, products, categories, brands, shipping_rates, addresses, "
                + "users cascade");
        UUID category = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        brand = UUID.randomUUID();
        product = UUID.randomUUID();
        sku = UUID.randomUUID();
        address = UUID.randomUUID();
        db.update("INSERT INTO brands(id,slug,name,status) VALUES (?, 'checkout-brand', 'Marca', 'ACTIVE')", brand);
        db.update("INSERT INTO categories(id,slug,name) VALUES (?, 'checkout-category', 'Categoría')", category);
        db.update("INSERT INTO products(id,brand_id,category_id,slug,name,status) "
                + "VALUES (?, ?, ?, 'checkout-product', 'Producto', 'ACTIVE')", product, brand, category);
        db.update("INSERT INTO product_skus(id,product_id,sku_code,stock_on_hand,stock_reserved) "
                + "VALUES (?, ?, 'CHECKOUT-1', 10, 0)", sku, product);
        db.update("INSERT INTO product_prices(id,sku_id,country,currency,amount) VALUES (?, ?, 'MX', 'MXN', 349)",
                UUID.randomUUID(), sku);
        db.update("INSERT INTO shipping_rates(id,brand_id,country,amount) VALUES (?, ?, 'MX', 80)",
                UUID.randomUUID(), brand);
        db.update("INSERT INTO users(id,auth_subject,email) VALUES (?, ?, 'buyer@example.invalid')", user, SUBJECT);
        db.update("INSERT INTO addresses(id,user_id,country,recipient_name,line1,city,state_region,postal_code,phone) "
                + "VALUES (?, ?, 'MX', 'Buyer', 'Calle 1', 'Ciudad', 'Estado', '00000', '5555555555')", address, user);
    }

    private CheckoutModels.Request request(String unitPrice, String lineTotal, String shipping, String total) {
        return new CheckoutModels.Request("MX", List.of(new CheckoutModels.Line(sku, 2)), address, "MERCADO_PAGO",
                List.of(new CheckoutModels.ExpectedLine(sku, 2, unitPrice, lineTotal)), shipping,
                new CheckoutModels.ExpectedTotal(total, "MXN"));
    }

    private CheckoutModels.Request validRequest() {
        return request("349.00", "698.00", "80.00", "778.00");
    }

    private CheckoutModels.Request singleUnitRequest() {
        return new CheckoutModels.Request("MX", List.of(new CheckoutModels.Line(sku, 1)), address, "MERCADO_PAGO",
                List.of(new CheckoutModels.ExpectedLine(sku, 1, "349.00", "349.00")), "80.00",
                new CheckoutModels.ExpectedTotal("429.00", "MXN"));
    }

    private long count(String table) {
        return db.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    @Test
    void createsAPendingPaymentOrderWithSnapshotAndReservation() {
        when(provider.createCheckout(any()))
                .thenReturn(new PaymentProvider.CheckoutResult("pref-1", "https://mp.example/pay"));

        var response = checkout.confirm("key-1", validRequest(), buyer);

        assertThat(response.status()).isEqualTo("PENDING_PAYMENT");
        assertThat(response.orderNumber()).startsWith("ECO-");
        assertThat(response.totals()).isEqualTo(new CheckoutModels.Totals("698.00", "80.00", "778.00"));
        assertThat(response.payment().provider()).isEqualTo("MERCADO_PAGO");
        assertThat(response.payment().status()).isEqualTo("PENDING");
        assertThat(response.payment().redirectUrl()).isEqualTo("https://mp.example/pay");
        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, response.id()))
                .isEqualTo("PENDING_PAYMENT");
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(2);
        assertThat(db.queryForObject("SELECT status FROM stock_reservations WHERE order_id = ?", String.class,
                response.id())).isEqualTo("HELD");
        assertThat(count("order_items")).isEqualTo(1);
        assertThat(count("payments")).isEqualTo(1);
        assertThat(count("idempotency_keys")).isEqualTo(1);
    }

    @Test
    void priceChangeLeavesNoOrderReservationOrPreference() {
        assertThatThrownBy(() -> checkout.confirm("key-price", request("350.00", "700.00", "80.00", "780.00"), buyer))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.code()).isEqualTo(ErrorCode.PRICE_CHANGED);
                    assertThat(ex.details()).isNotEmpty();
                });

        assertThat(count("orders")).isZero();
        assertThat(count("stock_reservations")).isZero();
        assertThat(count("payments")).isZero();
        assertThat(count("idempotency_keys")).isZero();
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
        verifyNoInteractions(provider);
    }

    @Test
    void transactionRejectsACatalogPriceChangedAfterTheQuote() {
        var staleLine = new CheckoutRepository.NewLine(sku, product, brand, "Producto", "{}", 1,
                new BigDecimal("348.00"), new BigDecimal("348.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, "LOW_IMPACT");

        assertThatThrownBy(() -> transactions.start(UUID.randomUUID(), "key-stale", "hash", List.of(staleLine),
                new CheckoutModels.ShippingAddress("Buyer", "Calle 1", null, "Ciudad", "Estado", "00000",
                        "5555555555"),
                "MX", "MXN", new BigDecimal("348.00"), new BigDecimal("80.00"), new BigDecimal("428.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, "2026.1"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.PRICE_CHANGED));

        assertThat(count("orders")).isZero();
        assertThat(count("stock_reservations")).isZero();
        assertThat(count("idempotency_keys")).isZero();
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
    }

    @Test
    void cancelsTheOrderAndReleasesTheStockWhenTheProviderRejectsDefinitively() {
        when(provider.createCheckout(any())).thenThrow(
                new PaymentProviderException("boom", null, PaymentProviderException.Failure.DEFINITIVE));

        assertThatThrownBy(() -> checkout.confirm("key-fail", validRequest(), buyer))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.PAYMENT_PROVIDER_ERROR));

        assertThat(count("orders")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT status FROM orders", String.class)).isEqualTo("CANCELLED");
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();
        assertThat(db.queryForObject("SELECT status FROM stock_reservations", String.class)).isEqualTo("RELEASED");
        assertThat(count("payments")).isZero();
    }

    @Test
    void definitiveFailureRequiresANewIdempotencyKeyForANewAttempt() {
        when(provider.createCheckout(any()))
                .thenThrow(new PaymentProviderException("rejected", null,
                        PaymentProviderException.Failure.DEFINITIVE))
                .thenReturn(new PaymentProvider.CheckoutResult("pref-2", "https://mp.example/pay-2"));

        assertThatThrownBy(() -> checkout.confirm("key-fail", validRequest(), buyer))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.PAYMENT_PROVIDER_ERROR));
        assertThatThrownBy(() -> checkout.confirm("key-fail", validRequest(), buyer))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.PAYMENT_PROVIDER_ERROR));
        assertThat(count("orders")).isEqualTo(1);
        assertThat(count("payments")).isZero();
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isZero();

        var recovered = checkout.confirm("key-fail-new", validRequest(), buyer);

        assertThat(recovered.status()).isEqualTo("PENDING_PAYMENT");
        assertThat(count("orders")).isEqualTo(2);
        assertThat(count("payments")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(2);
        verify(provider, times(2)).createCheckout(any());
    }

    @Test
    void keepsTheOrderAndReservationWhenTheProviderFailureIsAmbiguous() {
        when(provider.createCheckout(any())).thenThrow(new PaymentProviderException("timeout"));

        assertThatThrownBy(() -> checkout.confirm("key-ambiguous", validRequest(), buyer))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.PAYMENT_PROVIDER_ERROR));

        assertThat(db.queryForObject("SELECT status FROM orders", String.class)).isEqualTo("PENDING_PAYMENT");
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(2);
        assertThat(db.queryForObject("SELECT status FROM stock_reservations", String.class)).isEqualTo("HELD");
    }

    @Test
    void replayingTheSameKeyAfterReservingTheLastUnitReturnsTheStoredResponse() {
        db.update("UPDATE product_skus SET stock_on_hand = 1 WHERE id = ?", sku);
        when(provider.createCheckout(any()))
                .thenReturn(new PaymentProvider.CheckoutResult("pref-1", "https://mp.example/pay"));

        var first = checkout.confirm("key-last", singleUnitRequest(), buyer);
        var second = checkout.confirm("key-last", singleUnitRequest(), buyer);

        assertThat(second.orderNumber()).isEqualTo(first.orderNumber());
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(1);
        assertThat(count("orders")).isEqualTo(1);
        assertThat(count("stock_reservations")).isEqualTo(1);
        verify(provider, times(1)).createCheckout(any());
    }
}
