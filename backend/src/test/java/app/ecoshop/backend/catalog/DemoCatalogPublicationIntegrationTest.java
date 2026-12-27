package app.ecoshop.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.ecoshop.backend.error.ApiException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

@SpringBootTest(properties = {"ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN"})
@Testcontainers
class DemoCatalogPublicationIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate db;
    @Autowired DemoCatalogPublisher publisher;

    @Test
    void publishesOnlyAfterAllImpactCalculationsSucceedAndPreservesResultsOnRepeat() throws Exception {
        load("load-and-verify-2026.1.sql");
        load("load-demo-catalog.sql");
        assertThat(count("select count(*) from products where status = 'DRAFT'")).isEqualTo(6);
        assertThat(count("select count(*) from product_impact")).isZero();

        db.update("update products set origin_country = 'ZZ' where slug = 'manta-textil-reciclada'");
        assertThatThrownBy(publisher::publish).isInstanceOf(ApiException.class);
        assertThat(count("select count(*) from products where status = 'DRAFT'")).isEqualTo(6);
        assertThat(count("select count(*) from product_impact")).isZero();

        db.update("update products set origin_country = 'MX' where slug = 'manta-textil-reciclada'");
        publisher.publish();
        assertThat(count("select count(*) from products where status = 'ACTIVE'")).isEqualTo(6);
        assertThat(count("""
                select count(*) from product_impact where country = 'MX'
                and factor_set_version = '2026.1' and quality = 'ESTIMATED' and footprint_kg_co2e > 0
                """)).isEqualTo(6);
        var before = db.queryForList("select id, computed_at from product_impact order by id");
        load("load-demo-catalog.sql");
        publisher.publish();
        assertThat(count("select count(*) from products where status = 'ACTIVE'")).isEqualTo(6);
        assertThat(db.queryForList("select id, computed_at from product_impact order by id")).isEqualTo(before);

        var product = db.queryForObject("select id from products where slug = 'manta-textil-reciclada'", java.util.UUID.class);
        var originalSignature = db.queryForObject(
                "select input_signature from product_impact where product_id = ?", String.class, product);
        db.update("update product_images set alt = alt || ' actualizado' where product_id = ?", product);
        publisher.publish();
        assertThat(db.queryForList("select id, computed_at from product_impact order by id")).isEqualTo(before);

        db.update("""
                update product_materials set mass_kg = mass_kg + 1
                where id = (select id from product_materials where product_id = ? order by id limit 1)
                """, product);
        publisher.publish();
        assertThat(db.queryForObject("select input_signature from product_impact where product_id = ?",
                String.class, product)).isNotEqualTo(originalSignature);
        assertThat(db.queryForList("select id, computed_at from product_impact order by id")).isNotEqualTo(before);
    }

    private int count(String sql) {
        return db.queryForObject(sql, Integer.class);
    }

    private void load(String name) throws Exception {
        Path sql = Path.of("..", "test-data", name).toAbsolutePath();
        String destination = "/tmp/" + name;
        postgres.copyFileToContainer(MountableFile.forHostPath(sql), destination);
        var result = postgres.execInContainer("psql", "-U", postgres.getUsername(),
                "-d", postgres.getDatabaseName(), "-v", "ON_ERROR_STOP=1", "-f", destination);
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
    }
}
