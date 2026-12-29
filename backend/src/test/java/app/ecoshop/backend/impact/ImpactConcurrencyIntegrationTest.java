package app.ecoshop.backend.impact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "ecoshop.demo.country=MX")
@Testcontainers
class ImpactConcurrencyIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate db;
    @Autowired ImpactService impact;
    @Autowired TransactionTemplate transactions;
    private static final UUID PRODUCT = UUID.fromString("00000000-0000-7000-8000-000000000003");

    @Test
    void publicationAndActivationSerializeInBothOrders() throws Exception {
        db.execute("""
            insert into brands(id,slug,name,status) values ('00000000-0000-7000-8000-000000000001','test','Test','ACTIVE');
            insert into categories(id,slug,name) values ('00000000-0000-7000-8000-000000000002','test','Test');
            insert into products(id,brand_id,category_id,slug,name,status,origin_country,transport_mode,no_packaging)
            values ('00000000-0000-7000-8000-000000000003','00000000-0000-7000-8000-000000000001',
            '00000000-0000-7000-8000-000000000002','test','Test','ACTIVE','MX','ROAD',true);
            insert into materials(id,code,name_es,kind) values ('00000000-0000-7000-8000-000000000004','PET','PET','MATERIAL');
            insert into product_materials(id,product_id,material_code,mass_kg,is_packaging)
            values ('00000000-0000-7000-8000-000000000005','00000000-0000-7000-8000-000000000003','PET',2,false);
            insert into emission_factor_sets(id,version,status) values
            ('00000000-0000-7000-8000-000000000006','v1','ACTIVE'),
            ('00000000-0000-7000-8000-000000000007','v2','DRAFT');
            insert into emission_factors(id,set_version,code,kind,unit,value,source_name,source_year) values
            ('00000000-0000-7000-8000-000000000008','v1','PET','MATERIAL','kg CO2e/kg',2,'Test',2026),
            ('00000000-0000-7000-8000-000000000009','v1','ROAD','TRANSPORT','kg CO2e/t-km',0.1,'Test',2026),
            ('00000000-0000-7000-8000-000000000010','v2','PET','MATERIAL','kg CO2e/kg',3,'Test',2026),
            ('00000000-0000-7000-8000-000000000011','v2','ROAD','TRANSPORT','kg CO2e/t-km',0.1,'Test',2026);
            insert into country_distances(id,origin_country,destination_country,mode,distance_km)
            values ('00000000-0000-7000-8000-000000000012','MX','MX','ROAD',1000);
            """);

        try (var workers = Executors.newFixedThreadPool(2)) {
            var held = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var started = new CountDownLatch(1);
            var publication = workers.submit(() -> transactions.execute(status -> {
                impact.publish(PRODUCT, "MX");
                held.countDown();
                await(release);
                return null;
            }));
            try {
                await(held);
                var activation = workers.submit(() -> {
                    started.countDown();
                    return impact.activateAndRecalculate("v2");
                });
                await(started);
                assertThatThrownBy(() -> activation.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                release.countDown();
                publication.get(15, TimeUnit.SECONDS);
                assertThat(activation.get(15, TimeUnit.SECONDS)).isEqualTo(1);
                assertThat(db.queryForObject("select factor_set_version from product_impact", String.class)).isEqualTo("v2");
            } finally {
                release.countDown();
            }

            var activated = new CountDownLatch(1);
            var commit = new CountDownLatch(1);
            var publishing = new CountDownLatch(1);
            var activation = workers.submit(() -> transactions.execute(status -> {
                impact.activateAndRecalculate("v1");
                activated.countDown();
                await(commit);
                return null;
            }));
            try {
                await(activated);
                var nextPublication = workers.submit(() -> {
                    publishing.countDown();
                    return impact.publish(PRODUCT, "MX");
                });
                await(publishing);
                assertThatThrownBy(() -> nextPublication.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                commit.countDown();
                activation.get(15, TimeUnit.SECONDS);
                assertThat(nextPublication.get(15, TimeUnit.SECONDS).factorSetVersion()).isEqualTo("v1");
                assertThat(db.queryForObject("select factor_set_version from product_impact", String.class)).isEqualTo("v1");
            } finally {
                commit.countDown();
            }

            var editing = new CountDownLatch(1);
            var finishEdit = new CountDownLatch(1);
            var publishingAfterEdit = new CountDownLatch(1);
            var edit = workers.submit(() -> transactions.execute(status -> {
                db.update("update product_materials set mass_kg = 3 where product_id = ?", PRODUCT);
                editing.countDown();
                await(finishEdit);
                return null;
            }));
            try {
                await(editing);
                var directPublication = workers.submit(() -> {
                    publishingAfterEdit.countDown();
                    return impact.publish(PRODUCT, "MX");
                });
                await(publishingAfterEdit);
                assertThatThrownBy(() -> directPublication.get(300, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
                finishEdit.countDown();
                edit.get(15, TimeUnit.SECONDS);
                var result = directPublication.get(15, TimeUnit.SECONDS);
                assertThat(result.footprintKgCo2e()).isEqualByComparingTo("6.300");
                assertThat(db.queryForObject("select footprint_kg_co2e from product_impact",
                        java.math.BigDecimal.class)).isEqualByComparingTo("6.300");
                var computedAt = db.queryForObject("select computed_at from product_impact", java.sql.Timestamp.class);
                impact.publishIfChanged(PRODUCT, "MX");
                assertThat(db.queryForObject("select computed_at from product_impact", java.sql.Timestamp.class))
                        .isEqualTo(computedAt);
            } finally {
                finishEdit.countDown();
            }
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for transaction");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
