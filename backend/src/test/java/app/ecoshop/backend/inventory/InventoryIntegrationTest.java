package app.ecoshop.backend.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.security.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "ecoshop.demo.country=MX")
@Testcontainers
class InventoryIntegrationTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate db;
    @Autowired InventoryService inventory;
    @Autowired BrandStockService brandStock;
    @Autowired ReservationExpiryService expiry;
    static final UUID SKU = id(5);
    static final UUID SECOND = id(6);
    static final UUID ORDER = id(10);
    static final UUID OTHER = id(11);

    static UUID id(int n) {
        return UUID.fromString("00000000-0000-7000-8000-%012d".formatted(n));
    }

    @BeforeEach
    void seed() {
        db.execute("truncate stock_reservations, order_items, orders, product_prices, product_skus, products, categories, brands, users cascade");
        db.update("insert into users(id,auth_subject,email) values (?, 'brand-user', 'brand@example.com')", id(1));
        db.update("insert into brands(id,slug,name,status) values (?, 'test', 'Test', 'ACTIVE')", id(2));
        db.update("insert into brand_members(id,brand_id,user_id,role) values (?, ?, ?, 'OWNER')", id(20), id(2), id(1));
        db.update("insert into categories(id,slug,name) values (?, 'test', 'Test')", id(3));
        db.update("""
                insert into products(id,brand_id,category_id,slug,name,status,origin_country,transport_mode,no_packaging)
                values (?, ?, ?, 'test', 'Test', 'ACTIVE', 'MX', 'ROAD', true)
                """, id(4), id(2), id(3));
        for (UUID sku : List.of(SKU, SECOND)) {
            db.update("insert into product_skus(id,product_id,sku_code,stock_on_hand) values (?, ?, ?, 5)",
                    sku, id(4), sku.toString());
            db.update("insert into product_prices(id,sku_id,country,currency,amount) values (?, ?, 'MX', 'MXN', 10)",
                    UUID.randomUUID(), sku);
        }
        for (UUID order : List.of(ORDER, OTHER)) {
            db.update("""
                    insert into orders(id,order_number,user_id,country,currency,status,items_total,shipping_address)
                    values (?, ?, ?, 'MX', 'MXN', 'PENDING_PAYMENT', 40, '{}'::jsonb)
                    """, order, order.toString(), id(1));
            item(order, SKU, 4);
        }
    }

    void item(UUID order, UUID sku, int qty) {
        db.update("""
                insert into order_items(id,order_id,sku_id,product_id,brand_id,name,quantity,unit_price,line_total)
                values (?, ?, ?, ?, ?, 'Test', ?, 10, ?)
                """, UUID.randomUUID(), order, sku, id(4), id(2), qty, qty * 10);
    }

    @Test
    void concurrentOrdersCannotOversell() throws Exception {
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var tasks = List.of(ORDER, OTHER).stream().map(order -> workers.submit(() -> {
                start.await();
                try {
                    inventory.reserve(order);
                    return true;
                } catch (ApiException ex) {
                    assertThat(ex.code()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
                    assertThat(ex.details()).isNotEmpty();
                    return false;
                }
            })).toList();
            start.countDown();
            int success = 0;
            for (var task : tasks) if (task.get(15, TimeUnit.SECONDS)) success++;
            assertThat(success).isEqualTo(1);
        }
        assertThat(inventory.stock(SKU, "MX")).isEqualTo(new InventoryService.Stock(5, 4, 1));
        assertThat(db.queryForObject("select count(*) from stock_reservations", Integer.class)).isEqualTo(1);
    }

    @Test
    void failedMultiSkuReservationRollsBackEveryLine() {
        item(ORDER, SECOND, 6);
        assertThatThrownBy(() -> inventory.reserve(ORDER)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK));
        assertThat(inventory.stock(SKU, "MX").stockReserved()).isZero();
        assertThat(db.queryForObject("select count(*) from stock_reservations", Integer.class)).isZero();
    }

    @Test
    void retriesAndTransitionsDoNotDoubleCount() {
        inventory.reserve(ORDER);
        inventory.reserve(ORDER);
        inventory.release(ORDER);
        inventory.release(ORDER);
        assertThat(inventory.stock(SKU, "MX")).isEqualTo(new InventoryService.Stock(5, 0, 5));
        inventory.reserve(OTHER);
        inventory.consume(OTHER);
        inventory.consume(OTHER);
        assertThat(inventory.stock(SKU, "MX")).isEqualTo(new InventoryService.Stock(1, 0, 1));
        assertThatThrownBy(() -> inventory.consume(ORDER)).isInstanceOf(ApiException.class);
    }

    @Test
    void adjustmentsCannotReduceStockBelowReservations() {
        inventory.reserve(ORDER);
        var actor = new CurrentUser("brand-user", "brand@example.com", true);
        assertThatThrownBy(() -> brandStock.adjust(actor, SKU, 3)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.code()).isEqualTo(ErrorCode.STOCK_BELOW_RESERVED));
        assertThat(brandStock.adjust(actor, SKU, 4)).isEqualTo(new InventoryService.Stock(4, 4, 0));
    }

    @Test
    void expiryConsultsProbeAndPersistsIdempotentRelease() {
        Instant past = Instant.now().minusSeconds(60);
        inventory.reserve(ORDER, past);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        ReservationPaymentProbe probe = (order, country) -> {
            calls.incrementAndGet();
            return new ReservationPaymentProbe.Result(ReservationPaymentProbe.State.NO_PAYMENT, null);
        };
        var job = new ReservationExpiryJob(expiry, List.of(probe));
        job.run();
        job.run();
        assertThat(calls.get()).isEqualTo(1);
        assertThat(inventory.stock(SKU, "MX").stockReserved()).isZero();
        assertThat(db.queryForObject("select status from orders where id = ?", String.class, ORDER)).isEqualTo("EXPIRED");
        assertThat(db.queryForObject("select status from stock_reservations where order_id = ?", String.class, ORDER))
                .isEqualTo("RELEASED");
    }

    @Test
    void pendingCashExtendsAndFailuresKeepReservations() {
        Instant past = Instant.now().minusSeconds(60);
        inventory.reserve(ORDER, past);
        new ReservationExpiryJob(expiry, List.of((order, country) -> {
            throw new IllegalStateException("provider unavailable");
        })).run();
        assertThat(inventory.stock(SKU, "MX").stockReserved()).isEqualTo(4);
        Instant cashExpiry = Instant.now().plusSeconds(600);
        new ReservationExpiryJob(expiry, List.of((order, country) ->
                new ReservationPaymentProbe.Result(ReservationPaymentProbe.State.PENDING_CASH, cashExpiry))).run();
        assertThat(expiry.due(Instant.now())).isEmpty();
        assertThat(inventory.stock(SKU, "MX").stockReserved()).isEqualTo(4);
    }

    @Test
    void latePaymentCanOnlyReholdAvailableStock() {
        inventory.reserve(ORDER);
        inventory.release(ORDER);
        db.update("update orders set status = 'EXPIRED' where id = ?", ORDER);
        inventory.reserve(OTHER);
        assertThatThrownBy(() -> inventory.reholdReleased(ORDER, Instant.now().plusSeconds(60)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK));
        assertThat(inventory.stock(SKU, "MX").stockReserved()).isEqualTo(4);
        inventory.release(OTHER);
        inventory.reholdReleased(ORDER, Instant.now().plusSeconds(60));
        inventory.reholdReleased(ORDER, Instant.now().plusSeconds(60));
        inventory.consume(ORDER);
        assertThat(inventory.stock(SKU, "MX")).isEqualTo(new InventoryService.Stock(1, 0, 1));
    }

    @Test
    void staleExpiryCannotOverrideAnExtension() {
        Instant past = Instant.now().minusSeconds(60);
        inventory.reserve(ORDER, past);
        var candidate = expiry.due(Instant.now()).getFirst();
        expiry.apply(candidate, new ReservationPaymentProbe.Result(
                ReservationPaymentProbe.State.PENDING_CASH, Instant.now().plusSeconds(600)), Instant.now());
        expiry.apply(candidate, new ReservationPaymentProbe.Result(
                ReservationPaymentProbe.State.NO_PAYMENT, null), Instant.now());
        assertThat(inventory.stock(SKU, "MX").stockReserved()).isEqualTo(4);
        assertThat(db.queryForObject("select status from orders where id = ?", String.class, ORDER))
                .isEqualTo("PENDING_PAYMENT");
    }
}
