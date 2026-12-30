package app.ecoshop.backend.certification;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.impact.ImpactService;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class CertificationReviewServiceTest {
    private final PlatformAuthorization auth = mock(PlatformAuthorization.class);
    private final CertificationRepository repo = mock(CertificationRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final ImpactService impact = mock(ImpactService.class);
    private final CertificationReviewService service = new CertificationReviewService(auth, repo, audit,
            impact, new DemoProperties("MX", "MXN"), new ObjectMapper());
    private final UUID id = UUID.randomUUID();
    private void pending(String status, LocalDate until) {
        var user = new User(UUID.randomUUID(), "auth|admin", "admin@example.invalid", true,
                "Admin", true, null, null);
        when(auth.requireAdmin()).thenReturn(user);
        when(repo.find(id, true)).thenReturn(Optional.of(new CertificationRepository.Certification(
                id, UUID.randomUUID(), "LCA_REPORT", status, "issuer", "number", until,
                "file", "/private/file", null, null, null)));
    }
    @Test void terminalStateCannotBeReviewedAgain() {
        pending("VERIFIED", LocalDate.now().plusDays(1));
        assertThatThrownBy(() -> service.review(id, new CertificationReviewService.Review(
                "APPROVE", null, null, null, null, null))).isInstanceOf(ApiException.class);
        verify(repo, never()).updateReview(any(), any(), any(), any(), any(), any(), any());
    }
    @Test void otherRequiresExplanation() {
        pending("PENDING_REVIEW", LocalDate.now().plusDays(1));
        assertThatThrownBy(() -> service.review(id, new CertificationReviewService.Review(
                "REJECT", null, null, null, "OTHER", " "))).isInstanceOf(ApiException.class);
        verifyNoInteractions(audit, impact);
    }
    @Test void expiredCertificateCannotBeApproved() {
        pending("PENDING_REVIEW", LocalDate.now(java.time.ZoneOffset.UTC).minusDays(1));
        assertThatThrownBy(() -> service.review(id, new CertificationReviewService.Review(
                "APPROVE", null, null, null, null, null))).isInstanceOf(ApiException.class);
    }
    @Test void blankCorrectedFieldsAreRejectedEvenWhenRejecting() {
        pending("PENDING_REVIEW", LocalDate.now().plusDays(1));
        assertThatThrownBy(() -> service.review(id, new CertificationReviewService.Review(
                "REJECT", "   ", null, null, "ILLEGIBLE", null))).isInstanceOf(ApiException.class);
        verify(repo, never()).updateReview(any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(audit, impact);
    }
    @Test void todayIsValidAndDecisionIsAudited() {
        pending("PENDING_REVIEW", LocalDate.now(java.time.ZoneOffset.UTC));
        assertThat(service.review(id, new CertificationReviewService.Review(
                "APPROVE", null, null, null, null, null)).status()).isEqualTo("VERIFIED");
        verify(repo).appendReviewHistory(eq(id), any(), eq("APPROVE"), anyString());
        verify(audit).record(any(), eq("CERTIFICATION_REVIEWED"), eq("CERTIFICATION"), eq(id), any());
    }
}
