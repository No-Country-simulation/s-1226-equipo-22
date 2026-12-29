package app.ecoshop.backend.checkout.quote;

import static org.assertj.core.api.Assertions.assertThat;

import app.ecoshop.backend.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {"ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN"})
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class QuoteRepositoryIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate jdbc;
    @Autowired QuoteService service;
    private UUID brand;
    private UUID category;
    private UUID product;
    private UUID sku;
    private UUID address;

    @BeforeEach
    void seed() {
        brand = UUID.randomUUID();
        category = UUID.randomUUID();
        product = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        sku = UUID.randomUUID();
        address = UUID.randomUUID();
        jdbc.update("INSERT INTO brands(id,slug,name,status) VALUES (?, 'quote-brand', 'Marca', 'ACTIVE')", brand);
        jdbc.update("INSERT INTO categories(id,slug,name) VALUES (?, 'quote-category', 'Categoría')", category);
        jdbc.update("INSERT INTO products(id,brand_id,category_id,slug,name,status) "
                + "VALUES (?, ?, ?, 'quote-product', 'Producto', 'ACTIVE')", product, brand, category);
        jdbc.update("INSERT INTO product_skus(id,product_id,sku_code,stock_on_hand,stock_reserved) "
                + "VALUES (?, ?, 'QUOTE-1', 12, 2)", sku, product);
        jdbc.update("INSERT INTO product_prices(id,sku_id,country,currency,amount) VALUES (?, ?, 'MX', 'MXN', 349)",
                UUID.randomUUID(), sku);
        jdbc.update("INSERT INTO shipping_rates(id,brand_id,country,amount) VALUES (?, ?, 'MX', 80)",
                UUID.randomUUID(), brand);
        jdbc.update("INSERT INTO emission_factor_sets(id,version,status,published_at) "
                + "VALUES (?, '2026.1', 'ACTIVE', now())", UUID.randomUUID());
        jdbc.update("INSERT INTO users(id,auth_subject,email) VALUES (?, 'auth|quote', 'test@example.invalid')", user);
        jdbc.update("INSERT INTO addresses(id,user_id,country,recipient_name,line1,city,state_region,postal_code,phone) "
                + "VALUES (?, ?, 'MX', 'Prueba', 'Calle', 'Ciudad', 'Estado', '00000', '0000000000')", address, user);
    }

    @Test
    void readsLiveDataWithoutCreatingOrdersOrChangingStock() {
        var request = new QuoteModels.Request("MX", List.of(new QuoteModels.Line(sku, 2)), address);
        var result = service.quote(request, new CurrentUser("auth|quote", null, false));
        assertThat(result.totals()).isEqualTo(new QuoteModels.Totals("698.00", "80.00", "778.00"));
        assertThat(result.impactSummary().footprintKgCo2e()).isNull();
        service.quote(request, new CurrentUser("auth|quote", null, false));
        assertThat(jdbc.queryForObject("SELECT stock_reserved FROM product_skus WHERE id = ?", Integer.class, sku))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_reservations", Long.class)).isZero();
    }

    @Test
    void avoidedIsNullWhenAnyLineLacksBaseline() {
        jdbc.update("INSERT INTO product_impact(id,product_id,country,footprint_kg_co2e,kg_materials,"
                + "kg_packaging,kg_transport,quality,level,baseline_kg_co2e,factor_set_version,computed_at) "
                + "VALUES (?, ?, 'MX', 0.291, 0, 0, 0, 'ESTIMATED', 'LOW_IMPACT', 0.513, '2026.1', now())",
                UUID.randomUUID(), product);
        UUID secondProduct = UUID.randomUUID();
        UUID secondSku = UUID.randomUUID();
        jdbc.update("INSERT INTO products(id,brand_id,category_id,slug,name,status) "
                + "VALUES (?, ?, ?, 'quote-product-2', 'Producto 2', 'ACTIVE')", secondProduct, brand, category);
        jdbc.update("INSERT INTO product_skus(id,product_id,sku_code,stock_on_hand,stock_reserved) "
                + "VALUES (?, ?, 'QUOTE-2', 5, 0)", secondSku, secondProduct);
        jdbc.update("INSERT INTO product_prices(id,sku_id,country,currency,amount) VALUES (?, ?, 'MX', 'MXN', 100)",
                UUID.randomUUID(), secondSku);
        jdbc.update("INSERT INTO product_impact(id,product_id,country,footprint_kg_co2e,kg_materials,"
                + "kg_packaging,kg_transport,quality,level,baseline_kg_co2e,factor_set_version,computed_at) "
                + "VALUES (?, ?, 'MX', 0.400, 0, 0, 0, 'ESTIMATED', 'LOW_IMPACT', NULL, '2026.1', now())",
                UUID.randomUUID(), secondProduct);
        var request = new QuoteModels.Request("MX",
                List.of(new QuoteModels.Line(sku, 1), new QuoteModels.Line(secondSku, 1)), null);
        var result = service.quote(request, null);
        assertThat(result.impactSummary().footprintKgCo2e()).isEqualTo("0.69");
        assertThat(result.impactSummary().avoidedVsBaselineKgCo2e()).isNull();
    }
}
