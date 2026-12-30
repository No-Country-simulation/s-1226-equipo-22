package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.payment.MercadoPagoAdapter;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.security.CurrentUser;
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
 * Semántica de la {@code Idempotency-Key} (ARCHITECTURE §18.1, §18.3). Una repetición con el mismo
 * cuerpo devuelve la misma respuesta sin duplicar pedido, reserva ni preferencia; la misma clave con
 * un cuerpo distinto responde {@code 409 IDEMPOTENCY_KEY_REUSED}.
 */
@SpringBootTest(properties = {
        "ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN", "ecoshop.payment.access-token=TEST-TOKEN"})
@Testcontainers(disabledWithoutDocker = true)
class IdempotencyIntegrationTest {

    private static final String SUBJECT = "auth|checkout";
    private static final PaymentProvider.CheckoutResult PREFERENCE =
            new PaymentProvider.CheckoutResult("pref-1", "https://mp.example/pay");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    JdbcTemplate db;
    @Autowired
    CheckoutService checkout;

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

    private CheckoutModels.Request request(String unitPrice, String lineTotal, String total) {
        return new CheckoutModels.Request("MX", List.of(new CheckoutModels.Line(sku, 2)), address, "MERCADO_PAGO",
                List.of(new CheckoutModels.ExpectedLine(sku, 2, unitPrice, lineTotal)), "80.00",
                new CheckoutModels.ExpectedTotal(total, "MXN"));
    }

    private long count(String table) {
        return db.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    @Test
    void replayingTheSameKeyReusesTheOrderReservationAndPreference() {
        when(provider.createCheckout(any())).thenReturn(PREFERENCE);

        var first = checkout.confirm("same-key", request("349.00", "698.00", "778.00"), buyer);
        var second = checkout.confirm("same-key", request("349.00", "698.00", "778.00"), buyer);

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.orderNumber()).isEqualTo(first.orderNumber());
        assertThat(second.payment().redirectUrl()).isEqualTo(first.payment().redirectUrl());
        assertThat(count("orders")).isEqualTo(1);
        assertThat(count("stock_reservations")).isEqualTo(1);
        assertThat(count("payments")).isEqualTo(1);
        assertThat(count("idempotency_keys")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(2);
        verify(provider, times(1)).createCheckout(any());
    }

    @Test
    void reusingTheSameKeyWithADifferentBodyIsRejected() {
        when(provider.createCheckout(any())).thenReturn(PREFERENCE);
        checkout.confirm("same-key", request("349.00", "698.00", "778.00"), buyer);

        db.update("UPDATE product_prices SET amount = 350 WHERE sku_id = ?", sku);

        assertThatThrownBy(() -> checkout.confirm("same-key", request("350.00", "700.00", "780.00"), buyer))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED));
        assertThat(count("orders")).isEqualTo(1);
        verify(provider, times(1)).createCheckout(any());
    }
}
