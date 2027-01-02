package app.ecoshop.backend.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers
class FlywayMigrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired private DataSource dataSource;

    @Test
    void upgradesLegacyDeclaredTotalsWithoutChangingEstimatedResults() {
        String schema = "impact_upgrade_test";
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("1").load().migrate();
            jdbcTemplate.execute("""
                insert into impact_upgrade_test.brands(id,slug,name,status) values
                ('00000000-0000-7000-8000-000000000001','test','Test','ACTIVE');
                insert into impact_upgrade_test.categories(id,slug,name) values
                ('00000000-0000-7000-8000-000000000002','test','Test');
                insert into impact_upgrade_test.products(id,brand_id,category_id,slug,name,status) values
                ('00000000-0000-7000-8000-000000000003','00000000-0000-7000-8000-000000000001',
                 '00000000-0000-7000-8000-000000000002','declared','Declared','ACTIVE'),
                ('00000000-0000-7000-8000-000000000004','00000000-0000-7000-8000-000000000001',
                 '00000000-0000-7000-8000-000000000002','estimated','Estimated','ACTIVE');
                insert into impact_upgrade_test.emission_factor_sets(id,version,status) values
                ('00000000-0000-7000-8000-000000000005','v1','ACTIVE');
                insert into impact_upgrade_test.product_impact(id,product_id,country,footprint_kg_co2e,
                    kg_materials,kg_packaging,kg_transport,quality,level,factor_set_version,computed_at) values
                ('00000000-0000-7000-8000-000000000006','00000000-0000-7000-8000-000000000003',
                 'MX',7.5,5,2.3,0.2,'DECLARED','UNRATED','v1',now()),
                ('00000000-0000-7000-8000-000000000007','00000000-0000-7000-8000-000000000004',
                 'MX',6.5,4,2.3,0.2,'ESTIMATED','UNRATED','v1',now());
                """);
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
            assertThat(jdbcTemplate.queryForObject("""
                select count(*) from impact_upgrade_test.product_impact
                where quality = 'DECLARED' and declared_footprint_kg_co2e = 5
                  and kg_materials is null and kg_packaging is null
                  and footprint_kg_co2e = 5.2 and footprint_kg_co2e = declared_footprint_kg_co2e + kg_transport
                """, Integer.class)).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject("""
                select count(*) from impact_upgrade_test.product_impact
                where quality = 'ESTIMATED' and footprint_kg_co2e = 6.5 and kg_packaging = 2.3
                  and declared_footprint_kg_co2e is null
                """, Integer.class)).isEqualTo(1);
        } finally {
            jdbcTemplate.execute("drop schema if exists impact_upgrade_test cascade");
        }
    }

    @Test
    void flywayAppliesBaselineSchema() {
        Integer version = jdbcTemplate.queryForObject(
                "SELECT max(installed_rank) FROM flyway_schema_history", Integer.class);
        assertThat(version).isGreaterThanOrEqualTo(1);

        Integer tables = jdbcTemplate.queryForObject(
                """
                SELECT count(*) FROM information_schema.tables
                 WHERE table_schema = 'public'
                   AND table_name IN ('users', 'product_skus', 'orders', 'product_impact', 'faq_entries')
                """,
                Integer.class);
        assertThat(tables).isEqualTo(5);
    }

    @Test
    void flywayAppliesSupportEmailMigrationAndRegistersLatestVersion() {
        Integer version = jdbcTemplate.queryForObject("SELECT max(version::integer) FROM flyway_schema_history", Integer.class);
        assertThat(version).isEqualTo(12);
        Integer supportFields = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='support_requests' AND column_name IN ('closed_at','closure_key','closure_hash')",
                Integer.class);
        Integer indexes = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_indexes WHERE schemaname='public' AND indexname IN ('ix_email_outbox_due','ix_support_open_age')",
                Integer.class);
        assertThat(supportFields).isEqualTo(3);
        assertThat(indexes).isEqualTo(2);
    }

    @Test
    void brandApprovalStateMachineAndInvitationTokenHashIndexAreApplied() {
        Integer statusConstraint = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_constraint c
                  JOIN pg_class t ON t.oid = c.conrelid
                  JOIN pg_namespace n ON n.oid = t.relnamespace
                 WHERE n.nspname = 'public' AND t.relname = 'brands'
                   AND c.conname = 'chk_brands_status' AND c.contype = 'c'
                """, Integer.class);
        assertThat(statusConstraint).isEqualTo(1);

        Integer tokenHashIndex = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_indexes
                 WHERE schemaname = 'public' AND indexname = 'idx_brand_invitations_token_hash'
                   AND indexdef LIKE '%UNIQUE%'
                """, Integer.class);
        assertThat(tokenHashIndex).isEqualTo(1);

        // Una sola marca por cuenta: la unicidad por user_id protege la política frente a
        // registros y aceptaciones de invitación concurrentes (V12, ARCHITECTURE §13.2).
        Integer memberUserIndex = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_indexes
                 WHERE schemaname = 'public' AND tablename = 'brand_members'
                   AND indexdef LIKE '%UNIQUE%' AND indexdef LIKE '%(user_id)%'
                """, Integer.class);
        assertThat(memberUserIndex).isEqualTo(1);
    }

    @Test
    void adminCatalogMigrationKeepsOwnerWhenManagerMembershipIsOlder() {
        String schema = "brand_membership_upgrade_test";
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("11").load().migrate();
            jdbcTemplate.execute("""
                    insert into brand_membership_upgrade_test.users(id, auth_subject, email) values
                    ('00000000-0000-7000-8000-000000000001', 'membership-upgrade-user', 'member@example.invalid'),
                    ('00000000-0000-7000-8000-000000000006', 'membership-upgrade-owner-a', 'owner-a@example.invalid');
                    insert into brand_membership_upgrade_test.brands(id, slug, name, status) values
                    ('00000000-0000-7000-8000-000000000002', 'old-brand', 'Old brand', 'ACTIVE'),
                    ('00000000-0000-7000-8000-000000000003', 'new-brand', 'New brand', 'ACTIVE');
                    insert into brand_membership_upgrade_test.brand_members(id, brand_id, user_id, role, created_at) values
                    ('00000000-0000-7000-8000-000000000004', '00000000-0000-7000-8000-000000000002',
                     '00000000-0000-7000-8000-000000000001', 'MANAGER', '2026-01-01T00:00:00Z'),
                    ('00000000-0000-7000-8000-000000000005', '00000000-0000-7000-8000-000000000003',
                     '00000000-0000-7000-8000-000000000001', 'OWNER', '2026-02-01T00:00:00Z'),
                    ('00000000-0000-7000-8000-000000000007', '00000000-0000-7000-8000-000000000002',
                     '00000000-0000-7000-8000-000000000006', 'OWNER', '2026-01-15T00:00:00Z');
                    """);

            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();

            assertThat(jdbcTemplate.queryForObject("""
                    select id::text from brand_membership_upgrade_test.brand_members
                    where user_id = '00000000-0000-7000-8000-000000000001'
                    """, String.class)).isEqualTo("00000000-0000-7000-8000-000000000005");
            assertThat(jdbcTemplate.queryForObject("select count(*) from brand_membership_upgrade_test.brand_members",
                    Integer.class)).isEqualTo(2);
        } finally {
            jdbcTemplate.execute("drop schema if exists brand_membership_upgrade_test cascade");
        }
    }

    @Test
    void adminCatalogMigrationStopsWithoutDeletingWhenOneAccountOwnsMultipleBrands() {
        String schema = "brand_owner_conflict_upgrade_test";
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("11").load().migrate();
            jdbcTemplate.execute("""
                    insert into brand_owner_conflict_upgrade_test.users(id, auth_subject, email) values
                    ('00000000-0000-7000-8000-000000000011', 'multi-owner-upgrade-user', 'owner@example.invalid');
                    insert into brand_owner_conflict_upgrade_test.brands(id, slug, name, status) values
                    ('00000000-0000-7000-8000-000000000012', 'owner-brand-a', 'Owner brand A', 'ACTIVE'),
                    ('00000000-0000-7000-8000-000000000013', 'owner-brand-b', 'Owner brand B', 'ACTIVE');
                    insert into brand_owner_conflict_upgrade_test.brand_members(id, brand_id, user_id, role) values
                    ('00000000-0000-7000-8000-000000000014', '00000000-0000-7000-8000-000000000012',
                     '00000000-0000-7000-8000-000000000011', 'OWNER'),
                    ('00000000-0000-7000-8000-000000000015', '00000000-0000-7000-8000-000000000013',
                     '00000000-0000-7000-8000-000000000011', 'OWNER');
                    """);

            assertThatThrownBy(() -> Flyway.configure().dataSource(dataSource).schemas(schema)
                    .defaultSchema(schema).load().migrate())
                    .hasStackTraceContaining("V12 would remove the last OWNER");
            assertThat(jdbcTemplate.queryForObject("select count(*) from brand_owner_conflict_upgrade_test.brand_members",
                    Integer.class)).isEqualTo(2);
        } finally {
            jdbcTemplate.execute("drop schema if exists brand_owner_conflict_upgrade_test cascade");
        }
    }

    @Test
    void certificationSchemaSupportsReviewAndAutomaticExpiryHistory() {
        Integer certificationTables = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.tables
                 WHERE table_schema = 'public'
                   AND table_name IN ('certifications', 'product_certifications',
                                      'certification_review_history', 'brand_members')
                """, Integer.class);
        assertThat(certificationTables).isEqualTo(4);

        Boolean actorNullable = jdbcTemplate.queryForObject("""
                SELECT is_nullable = 'YES' FROM information_schema.columns
                 WHERE table_schema = 'public' AND table_name = 'certification_review_history'
                   AND column_name = 'actor_id'
                """, Boolean.class);
        Boolean timestampHasDefault = jdbcTemplate.queryForObject("""
                SELECT column_default IS NOT NULL FROM information_schema.columns
                 WHERE table_schema = 'public' AND table_name = 'certification_review_history'
                   AND column_name = 'occurred_at'
                """, Boolean.class);
        Integer sequenceUnique = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_indexes
                 WHERE schemaname = 'public' AND tablename = 'certification_review_history'
                   AND indexdef LIKE '%(certification_id, sequence)%'
                """, Integer.class);
        assertThat(actorNullable).isTrue();
        assertThat(timestampHasDefault).isTrue();
        assertThat(sequenceUnique).isEqualTo(1);
    }
}
