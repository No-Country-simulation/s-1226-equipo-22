package app.ecoshop.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

@SpringBootTest(properties = {
        "ecoshop.demo.country=MX",
        "ecoshop.demo.currency=MXN",
        "ecoshop.catalog.build-key=test-build-key"
})
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class CatalogRepositoryIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate jdbc;
    @Autowired CatalogService service;
    private UUID product;
    private UUID alternative;
    private UUID sku;

    @BeforeEach
    void seed() {
        UUID brand = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        product = UUID.randomUUID();
        alternative = UUID.randomUUID();
        sku = UUID.randomUUID();
        UUID otherSku = UUID.randomUUID();
        jdbc.update("INSERT INTO brands(id,slug,name,status) VALUES (?, 'test-brand', 'Marca', 'ACTIVE')", brand);
        jdbc.update("INSERT INTO categories(id,slug,name) VALUES (?, 'test-category', 'Categoría')", category);
        jdbc.update("INSERT INTO products(id,brand_id,category_id,slug,name,status,origin_country,transport_mode) "
                + "VALUES (?, ?, ?, 'test-product', 'Producto', 'ACTIVE', 'MX', 'ROAD')", product, brand, category);
        jdbc.update("INSERT INTO products(id,brand_id,category_id,slug,name,status,origin_country,transport_mode) "
                + "VALUES (?, ?, ?, 'test-alternative', 'Alternativa', 'ACTIVE', 'MX', 'ROAD')", alternative, brand, category);
        jdbc.update("INSERT INTO product_skus(id,product_id,sku_code,stock_on_hand,stock_reserved) "
                + "VALUES (?, ?, 'TEST-1', 12, 2), (?, ?, 'TEST-2', 3, 0)", sku, product, otherSku, alternative);
        jdbc.update("INSERT INTO product_prices(id,sku_id,country,currency,amount) "
                + "VALUES (?, ?, 'MX', 'MXN', 349), (?, ?, 'MX', 'MXN', 400)",
                UUID.randomUUID(), sku, UUID.randomUUID(), otherSku);
        jdbc.update("INSERT INTO emission_factor_sets(id,version,status) VALUES (?, 'test-set', 'ACTIVE')",
                UUID.randomUUID());
        jdbc.update("INSERT INTO product_impact(id,product_id,country,footprint_kg_co2e,kg_materials,kg_packaging,"
                + "kg_transport,quality,level,baseline_kg_co2e,factor_set_version,computed_at) "
                + "VALUES (?, ?, 'MX', 0.500, 0.4, 0.05, 0.05, 'ESTIMATED', 'MEDIUM_IMPACT', 0.6, 'test-set', now()), "
                + "(?, ?, 'MX', 0.250, 0.2, 0.025, 0.025, 'ESTIMATED', 'LOW_IMPACT', 0.6, 'test-set', now())",
                UUID.randomUUID(), product, UUID.randomUUID(), alternative);
    }

    @Test
    void queriesRealSchemaAndLiveStock() {
        var page = service.list("MX", "test-category", null, "MX", "test-brand", null,
                "Producto", "price_asc", 0, 48);
        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items().getFirst().id()).isEqualTo(product);
        assertThat(page.items().getFirst().impact().footprintKgCo2e()).isEqualTo("0.50");
        assertThat(service.alternatives("test-product", "MX")).extracting(CatalogModels.Product::id)
                .containsExactly(alternative);
        assertThat(service.prices("MX", List.of(sku)).getFirst().availableQuantity()).isEqualTo(10);
        jdbc.update("UPDATE product_skus SET stock_reserved = 4 WHERE id = ?", sku);
        assertThat(service.prices("MX", List.of(sku)).getFirst().availableQuantity()).isEqualTo(8);
        assertThat(service.filters("MX").categories()).extracting(CatalogModels.Category::slug)
                .contains("test-category");
        assertThatThrownBy(() -> service.export("MX", null)).isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.export("MX", "wrong-key")).isInstanceOf(CatalogFailure.class);
        var export = service.export("MX", "test-build-key");
        assertThat(export.country()).isEqualTo("MX");
        assertThat(export.products()).extracting(CatalogModels.Product::slug)
                .containsExactly("test-alternative", "test-product");
        assertThat(export.products().getFirst().skus().getFirst().price().amount()).isEqualTo("400.00");
        assertThat(export.products().get(1).skus().getFirst().availableQuantity()).isEqualTo(8);
        assertThat(export.brands()).extracting(CatalogModels.BrandProfile::slug).containsExactly("test-brand");
        assertThat(export.categories()).extracting(CatalogModels.Category::slug).containsExactly("test-category");
    }
}
