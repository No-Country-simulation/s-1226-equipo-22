package app.ecoshop.backend.impact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "ecoshop.demo.country=MX")
@Testcontainers
@Transactional
class ImpactServiceIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired ImpactService impact;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired ImpactReportController reports;
    private static final UUID PRODUCT = UUID.fromString("00000000-0000-7000-8000-000000000003");

    @BeforeEach
    void fixture() {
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
            insert into impact_config(id,key,value) values
            ('00000000-0000-7000-8000-000000000013','LOW_MAX_RATIO','0.75'),
            ('00000000-0000-7000-8000-000000000014','MEDIUM_MAX_RATIO','1.25');
            insert into category_baselines(id,category_id,factor_set_version,kg_co2e_per_unit,source_name,source_year)
            values ('00000000-0000-7000-8000-000000000015','00000000-0000-7000-8000-000000000002','v1',6,'Test',2026);
            """);
    }

    @Test
    void previewDoesNotWriteAndPublicationPersistsTraceableResult() {
        var preview = impact.preview(PRODUCT, "MX");
        assertThat(preview.footprintKgCo2e()).isEqualByComparingTo("4.200");
        assertThat(preview.quality()).isEqualTo("ESTIMATED");
        assertThat(preview.level()).isEqualTo("LOW_IMPACT");
        assertThat(preview.sources()).hasSize(2);
        assertThat(db.queryForObject("select count(*) from product_impact", Integer.class)).isZero();
        impact.publish(PRODUCT, "MX");
        assertThat(db.queryForObject("select factor_set_version from product_impact", String.class)).isEqualTo("v1");
    }

    @Test
    void activationRecalculatesWithoutDuplicating() {
        db.execute("""
            insert into users(id,auth_subject,email) values
            ('00000000-0000-7000-8000-000000000016','test-subject','test@example.com');
            insert into orders(id,order_number,user_id,country,currency,status,items_total,shipping_address,
                impact_footprint_kg_co2e,factor_set_version) values
            ('00000000-0000-7000-8000-000000000017','ECO-TEST','00000000-0000-7000-8000-000000000016',
            'MX','MXN','PAID',10,'{}',4.2,'v1');
            insert into order_items(id,order_id,sku_id,product_id,brand_id,name,quantity,unit_price,line_total,
                footprint_kg_co2e_unit,baseline_kg_co2e,impact_level) values
            ('00000000-0000-7000-8000-000000000018','00000000-0000-7000-8000-000000000017',
            '00000000-0000-7000-8000-000000000019','00000000-0000-7000-8000-000000000003',
            '00000000-0000-7000-8000-000000000001','Test',1,10,10,4.2,6,'LOW_IMPACT');
            """);
        impact.publish(PRODUCT, "MX");
        assertThat(impact.activateAndRecalculate("v2")).isEqualTo(1);
        assertThat(db.queryForObject("select footprint_kg_co2e from product_impact", BigDecimal.class))
                .isEqualByComparingTo("6.200");
        assertThat(db.queryForObject("select count(*) from product_impact", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("select impact_footprint_kg_co2e from orders", BigDecimal.class))
                .isEqualByComparingTo("4.2");
        assertThat(db.queryForObject("select factor_set_version from orders", String.class)).isEqualTo("v1");
        assertThat(db.queryForObject("select footprint_kg_co2e_unit from order_items", BigDecimal.class))
                .isEqualByComparingTo("4.2");
    }

    @Test
    void missingFactorAndCountryNeverProduceAnEstimate() {
        db.update("delete from emission_factors where set_version = 'v1' and code = 'PET'");
        assertThatThrownBy(() -> impact.publish(PRODUCT, "MX")).isInstanceOf(ApiException.class);
        for (var operation : java.util.List.<org.assertj.core.api.ThrowableAssert.ThrowingCallable>of(
                () -> impact.preview(PRODUCT, "US"), () -> impact.publish(PRODUCT, "US"))) {
            assertThatThrownBy(operation).isInstanceOfSatisfying(ApiException.class, error -> {
                assertThat(error.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                assertThat(error.code()).isEqualTo(ErrorCode.COUNTRY_NOT_ENABLED);
            });
        }
        assertThat(db.queryForObject("select count(*) from product_impact", Integer.class)).isZero();
    }

    @Test
    void declaredFootprintReplacesMaterialCalculation() {
        db.update("update products set declared_footprint_kg_co2e = 5 where id = ?", PRODUCT);
        var result = impact.preview(PRODUCT, "MX");
        assertThat(result.quality()).isEqualTo("DECLARED");
        assertThat(result.footprintKgCo2e()).isEqualByComparingTo("5.200");
        assertThat(result.declaredFootprintKgCo2e()).isEqualByComparingTo("5.000");
        assertThat(result.kgMaterials()).isNull();
        assertThat(result.kgPackaging()).isNull();
        assertThat(result.kgTransport()).isEqualByComparingTo("0.200");
        assertThat(json.writeValueAsString(result)).contains("\"kg_materials\":null", "\"kg_packaging\":null",
                "\"declared_footprint_kg_co2e\":5.000");
        impact.publish(PRODUCT, "MX");
        assertThat(db.queryForObject("select declared_footprint_kg_co2e from product_impact", BigDecimal.class))
                .isEqualByComparingTo("5.000");
        assertThat(db.queryForObject("select kg_materials from product_impact", BigDecimal.class)).isNull();
        assertThat(db.queryForObject("select kg_packaging from product_impact", BigDecimal.class)).isNull();

        db.update("update products set declared_footprint_kg_co2e = null where id = ?", PRODUCT);
        impact.publish(PRODUCT, "MX");
        assertThat(db.queryForObject("select declared_footprint_kg_co2e from product_impact", BigDecimal.class)).isNull();
        assertThat(db.queryForObject("select kg_materials from product_impact", BigDecimal.class))
                .isEqualByComparingTo("4.000");
    }

    @Test
    void packagingContributesToMaterialsAndTransport() {
        db.execute("""
            update products set no_packaging = false where id = '00000000-0000-7000-8000-000000000003';
            insert into product_materials(id,product_id,material_code,mass_kg,is_packaging)
            values ('00000000-0000-7000-8000-000000000020','00000000-0000-7000-8000-000000000003','PET',1,true);
            """);
        var result = impact.preview(PRODUCT, "MX");
        assertThat(result.declaredFootprintKgCo2e()).isNull();
        assertThat(result.kgMaterials()).isEqualByComparingTo("4.000");
        assertThat(result.kgPackaging()).isEqualByComparingTo("2.000");
        assertThat(result.kgTransport()).isEqualByComparingTo("0.300");
        assertThat(result.footprintKgCo2e()).isEqualByComparingTo("6.300");
        assertThat(result.level()).isEqualTo("MEDIUM_IMPACT");
    }

    @Test
    void missingDistanceOrPackagingPreventsPublication() {
        db.update("update products set no_packaging = false where id = ?", PRODUCT);
        assertThatThrownBy(() -> impact.preview(PRODUCT, "MX")).isInstanceOf(ApiException.class);
        db.update("update products set no_packaging = true where id = ?", PRODUCT);
        db.update("delete from country_distances");
        assertThatThrownBy(() -> impact.publish(PRODUCT, "MX")).isInstanceOf(ApiException.class);
        assertThat(db.queryForObject("select count(*) from product_impact", Integer.class)).isZero();
    }

    @Test
    void missingBaselineIsUnratedAndInvalidFactorUnitsAreRejected() {
        db.update("delete from category_baselines");
        var result = impact.preview(PRODUCT, "MX");
        assertThat(result.level()).isEqualTo("UNRATED");
        assertThat(result.baselineKgCo2e()).isNull();
        assertThat(json.writeValueAsString(result)).contains("\"baseline_kg_co2e\":null");
        db.update("update emission_factors set unit = 'unknown' where set_version = 'v1' and code = 'ROAD'");
        assertThatThrownBy(() -> impact.preview(PRODUCT, "MX")).isInstanceOf(ApiException.class);
    }

    @Test
    void reportsRequireCompleteDataForEachMetricAndPeriod() {
        UUID user = UUID.fromString("00000000-0000-7000-8000-000000000030");
        db.update("insert into users(id,auth_subject,email) values (?, 'report-user', 'report@example.com')", user);
        var empty = reports.reportFor(user);
        assertThat(empty.totalFootprintKgCo2e()).isEqualByComparingTo("0");
        assertThat(empty.totalAvoidedVsBaselineKgCo2e()).isNull();
        db.execute("""
            insert into orders(id,order_number,user_id,country,currency,status,items_total,shipping_address,
                impact_footprint_kg_co2e,impact_avoided_kg_co2e,created_at) values
            ('00000000-0000-7000-8000-000000000031','R-A','00000000-0000-7000-8000-000000000030',
             'MX','MXN','PAID',10,'{}',4,2.5,'2026-01-10T00:00:00Z'),
            ('00000000-0000-7000-8000-000000000032','R-B','00000000-0000-7000-8000-000000000030',
             'MX','MXN','PAID',10,'{}',3,null,'2026-01-20T00:00:00Z'),
            ('00000000-0000-7000-8000-000000000033','R-C','00000000-0000-7000-8000-000000000030',
             'MX','MXN','PAID',10,'{}',2,1.5,'2026-02-10T00:00:00Z'),
            ('00000000-0000-7000-8000-000000000034','R-D','00000000-0000-7000-8000-000000000030',
             'MX','MXN','REFUNDED',10,'{}',null,null,'2026-02-11T00:00:00Z');
            """);
        var mixed = reports.reportFor(user);
        assertThat(mixed.orders()).isEqualTo(3);
        assertThat(mixed.totalFootprintKgCo2e()).isEqualByComparingTo("9");
        assertThat(mixed.totalAvoidedVsBaselineKgCo2e()).isNull();
        assertThat(mixed.monthly().getFirst().avoided()).isNull();
        assertThat(mixed.monthly().getLast().avoided()).isEqualByComparingTo("1.5");

        db.update("update orders set impact_footprint_kg_co2e = null, impact_avoided_kg_co2e = 1 where order_number = 'R-B'");
        var missingFootprint = reports.reportFor(user);
        assertThat(missingFootprint.totalFootprintKgCo2e()).isNull();
        assertThat(missingFootprint.monthly().getFirst().footprint()).isNull();
        assertThat(missingFootprint.totalAvoidedVsBaselineKgCo2e()).isEqualByComparingTo("5");
        db.update("update orders set impact_footprint_kg_co2e = 3 where order_number = 'R-B'");
        var complete = reports.reportFor(user);
        assertThat(complete.totalFootprintKgCo2e()).isEqualByComparingTo("9");
        assertThat(complete.totalAvoidedVsBaselineKgCo2e()).isEqualByComparingTo("5");
    }

    @Test
    void certificationsMustBelongToTheProductBrandAndBeCurrent() {
        db.execute("""
            insert into brands(id,slug,name,status) values ('00000000-0000-7000-8000-000000000021','other','Other','ACTIVE');
            insert into certifications(id,brand_id,type,status,valid_until) values
            ('00000000-0000-7000-8000-000000000022','00000000-0000-7000-8000-000000000021','LCA_REPORT','VERIFIED',null),
            ('00000000-0000-7000-8000-000000000023','00000000-0000-7000-8000-000000000021','CARBON_NEUTRAL','VERIFIED',null),
            ('00000000-0000-7000-8000-000000000024','00000000-0000-7000-8000-000000000001','LCA_REPORT','VERIFIED',current_date - 1);
            insert into product_certifications(id,product_id,certification_id) values
            ('00000000-0000-7000-8000-000000000025','00000000-0000-7000-8000-000000000003','00000000-0000-7000-8000-000000000022'),
            ('00000000-0000-7000-8000-000000000026','00000000-0000-7000-8000-000000000003','00000000-0000-7000-8000-000000000023'),
            ('00000000-0000-7000-8000-000000000027','00000000-0000-7000-8000-000000000003','00000000-0000-7000-8000-000000000024');
            update products set declared_footprint_kg_co2e = 5 where id = '00000000-0000-7000-8000-000000000003';
            """);
        var result = impact.preview(PRODUCT, "MX");
        assertThat(result.quality()).isEqualTo("DECLARED");
        assertThat(result.level()).isEqualTo("MEDIUM_IMPACT");

        db.update("update certifications set brand_id = ? where id in (?, ?)",
                UUID.fromString("00000000-0000-7000-8000-000000000001"),
                UUID.fromString("00000000-0000-7000-8000-000000000022"),
                UUID.fromString("00000000-0000-7000-8000-000000000023"));
        result = impact.preview(PRODUCT, "MX");
        assertThat(result.quality()).isEqualTo("VERIFIED");
        assertThat(result.level()).isEqualTo("NEUTRAL");
    }
}
