package app.ecoshop.backend.certification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.impact.ImpactService;
import app.ecoshop.backend.security.CurrentUser;
import app.ecoshop.backend.security.CurrentUserProvider;
import jakarta.servlet.MultipartConfigElement;
import java.time.LocalDate;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "ecoshop.demo.country=MX",
        "CERTIFICATION_MAX_FILE_SIZE=5MB",
        "CERTIFICATION_MAX_REQUEST_SIZE=6MB"
})
@Testcontainers(disabledWithoutDocker = true)
class CertificationWorkflowIntegrationTest {
    private static final String BRAND_SUBJECT = "cert-brand-user";
    private static final String OTHER_BRAND_SUBJECT = "cert-other-brand-user";
    private static final String ADMIN_SUBJECT = "cert-platform-admin";
    private static final UUID BRAND_USER = id(1);
    private static final UUID OTHER_BRAND_USER = id(2);
    private static final UUID ADMIN_USER = id(3);
    private static final UUID BRAND = id(10);
    private static final UUID OTHER_BRAND = id(11);
    private static final UUID PRODUCT = id(20);
    private static final UUID CERTIFICATION = id(30);
    private static final UUID OTHER_CERTIFICATION = id(31);
    private static final UUID EXPIRED_CERTIFICATION = id(32);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate db;
    @Autowired CertificationSubmissionService submissions;
    @Autowired CertificationDocumentService documents;
    @Autowired CertificationQueryService queries;
    @Autowired CertificationReviewService reviews;
    @Autowired CertificationExpiryJob expiryJob;
    @Autowired MultipartConfigElement multipartConfig;

    @MockitoBean CurrentUserProvider identity;
    @MockitoBean PrivateDocumentSigner signer;
    @MockitoBean ImpactService impact;

    @BeforeEach
    void seed() {
        db.execute("truncate certification_review_history, audit_log, product_certifications, certifications, "
                + "products, categories, brand_members, brands, users cascade");
        db.update("insert into users(id, auth_subject, email, is_platform_admin) values (?, ?, ?, false)",
                BRAND_USER, BRAND_SUBJECT, "brand@example.invalid");
        db.update("insert into users(id, auth_subject, email, is_platform_admin) values (?, ?, ?, false)",
                OTHER_BRAND_USER, OTHER_BRAND_SUBJECT, "other@example.invalid");
        db.update("insert into users(id, auth_subject, email, is_platform_admin) values (?, ?, ?, true)",
                ADMIN_USER, ADMIN_SUBJECT, "admin@example.invalid");
        db.update("insert into brands(id, slug, name, status) values (?, 'cert-brand', 'Marca', 'ACTIVE')", BRAND);
        db.update("insert into brands(id, slug, name, status) values (?, 'cert-other-brand', 'Otra', 'ACTIVE')",
                OTHER_BRAND);
        db.update("insert into brand_members(id, brand_id, user_id, role) values (?, ?, ?, 'OWNER')",
                id(12), BRAND, BRAND_USER);
        db.update("insert into brand_members(id, brand_id, user_id, role) values (?, ?, ?, 'MANAGER')",
                id(13), OTHER_BRAND, OTHER_BRAND_USER);
        db.update("insert into categories(id, slug, name) values (?, 'cert-category', 'Categoría')", id(14));
        db.update("insert into products(id, brand_id, category_id, slug, name, status) "
                + "values (?, ?, ?, 'cert-product', 'Producto', 'ACTIVE')", PRODUCT, BRAND, id(14));
        insertCertification(CERTIFICATION, BRAND, "PENDING_REVIEW", "issuer-a", "number-a", "a.pdf", "CURRENT_DATE + 30");
        insertCertification(OTHER_CERTIFICATION, OTHER_BRAND, "PENDING_REVIEW", "issuer-b", "number-b", "b.pdf", "CURRENT_DATE + 30");
        insertCertification(EXPIRED_CERTIFICATION, BRAND, "VERIFIED", "issuer-expired", "number-expired", "expired.pdf",
                "CURRENT_DATE - 1");
        db.update("insert into product_certifications(id, product_id, certification_id) values (?, ?, ?)",
                id(40), PRODUCT, CERTIFICATION);
        db.update("insert into product_certifications(id, product_id, certification_id) values (?, ?, ?)",
                id(41), PRODUCT, EXPIRED_CERTIFICATION);
    }

    @Test
    void brandListsOnlyItsOwnCertificationsAndCannotSignAnotherBrandsDocument() {
        when(identity.requireCurrentUser()).thenReturn(current(BRAND_SUBJECT));
        when(signer.sign("/certifications/a.pdf")).thenReturn("https://images.example/a.pdf?ik-t=1&ik-s=test");

        var listed = submissions.list();
        assertThat(listed).extracting(CertificationQueryService.Summary::id)
                .contains(CERTIFICATION, EXPIRED_CERTIFICATION)
                .doesNotContain(OTHER_CERTIFICATION);
        assertThat(documents.brandDocument(CERTIFICATION)).contains("ik-t=1");
        assertThatThrownBy(() -> documents.brandDocument(OTHER_CERTIFICATION))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.FORBIDDEN));
        verify(signer, times(1)).sign("/certifications/a.pdf");
        verify(signer, never()).sign("/certifications/b.pdf");
    }

    @Test
    void nonAdministratorCannotReadAdministrativeQueue() {
        when(identity.requireCurrentUser()).thenReturn(current(BRAND_SUBJECT));

        assertThatThrownBy(queries::pending)
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    @Test
    void concurrentDecisionsPersistOneOutcomeAndOneHistoryEntry() throws Exception {
        when(identity.requireCurrentUser()).thenReturn(current(ADMIN_SUBJECT));
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var approve = workers.submit(() -> reviewAfter(start,
                    new CertificationReviewService.Review("APPROVE", null, null, null, null, null)));
            var reject = workers.submit(() -> reviewAfter(start,
                    new CertificationReviewService.Review("REJECT", null, null, null, "ILLEGIBLE", null)));
            start.countDown();
            var outcomes = List.of(approve.get(15, TimeUnit.SECONDS), reject.get(15, TimeUnit.SECONDS));
            assertThat(outcomes).filteredOn(CertificationReviewService.Result.class::isInstance).hasSize(1);
            assertThat(outcomes).filteredOn(ApiException.class::isInstance).hasSize(1);
            assertThat(outcomes).filteredOn(ApiException.class::isInstance)
                    .extracting(ApiException.class::cast)
                    .allSatisfy(error -> assertThat(error.code()).isEqualTo(ErrorCode.INVALID_REVIEW_STATE));
        }

        assertThat(db.queryForObject("select status from certifications where id = ?", String.class, CERTIFICATION))
                .isIn("VERIFIED", "REJECTED");
        assertThat(db.queryForObject("select count(*) from certification_review_history where certification_id = ?",
                Integer.class, CERTIFICATION)).isEqualTo(1);
        assertThat(db.queryForObject("select count(*) from audit_log where entity_id = ? and action = 'CERTIFICATION_REVIEWED'",
                Integer.class, CERTIFICATION)).isEqualTo(1);
    }

    @Test
    void failedImpactRefreshRollsBackDecisionHistoryAndAuditTogether() {
        when(identity.requireCurrentUser()).thenReturn(current(ADMIN_SUBJECT));
        doThrow(new IllegalStateException("test impact failure")).when(impact).publishIfChanged(PRODUCT, "MX");

        assertThatThrownBy(() -> reviews.review(CERTIFICATION,
                new CertificationReviewService.Review("APPROVE", null, null, null, null, null)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(db.queryForObject("select status from certifications where id = ?", String.class, CERTIFICATION))
                .isEqualTo("PENDING_REVIEW");
        assertThat(db.queryForObject("select count(*) from certification_review_history where certification_id = ?",
                Integer.class, CERTIFICATION)).isZero();
        assertThat(db.queryForObject("select count(*) from audit_log where entity_id = ? and action = 'CERTIFICATION_REVIEWED'",
                Integer.class, CERTIFICATION)).isZero();
    }

    @Test
    void expiryUpdatesStatusHistoryAndProductImpactOnce() {
        expiryJob.run();

        assertThat(db.queryForObject("select status from certifications where id = ?", String.class,
                EXPIRED_CERTIFICATION)).isEqualTo("EXPIRED");
        assertThat(db.queryForObject("select decision from certification_review_history where certification_id = ?",
                String.class, EXPIRED_CERTIFICATION)).isEqualTo("EXPIRE");
        assertThat(db.queryForObject("select actor_id from certification_review_history where certification_id = ?",
                UUID.class, EXPIRED_CERTIFICATION)).isNull();
        assertThat(db.queryForObject("select occurred_at from certification_review_history where certification_id = ?",
                java.time.OffsetDateTime.class, EXPIRED_CERTIFICATION)).isNotNull();
        verify(impact, times(1)).publishIfChanged(PRODUCT, "MX");
    }

    @Test
    void multipartLimitsMatchTheConfiguredCertificationUploadLimit() {
        assertThat(multipartConfig.getMaxFileSize()).isEqualTo(5L * 1024 * 1024);
        assertThat(multipartConfig.getMaxRequestSize()).isEqualTo(6L * 1024 * 1024);
    }

    private Object reviewAfter(CountDownLatch start, CertificationReviewService.Review request) throws Exception {
        start.await();
        try {
            return reviews.review(CERTIFICATION, request);
        } catch (ApiException error) {
            return error;
        }
    }

    private void insertCertification(UUID certification, UUID brand, String status, String issuer,
            String number, String filename, String validUntilExpression) {
        db.update("insert into certifications(id, brand_id, type, status, issuer, certificate_number, valid_until, "
                        + "document_file_id, document_path) values (?, ?, 'ECOLABEL', ?, ?, ?, "
                        + validUntilExpression + ", ?, ?)",
                certification, brand, status, issuer, number, "file-" + filename, "/certifications/" + filename);
    }

    private static CurrentUser current(String subject) {
        return new CurrentUser(subject, subject + "@example.invalid", true);
    }

    private static UUID id(int value) {
        return UUID.fromString("00000000-0000-7000-8000-%012d".formatted(value));
    }
}
