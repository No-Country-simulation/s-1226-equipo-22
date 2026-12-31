package app.ecoshop.backend.certification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CertificationQueryServiceTest {
    private final PlatformAuthorization authorization = mock(PlatformAuthorization.class);
    private final CertificationRepository repository = mock(CertificationRepository.class);
    private final CertificationQueryService service = new CertificationQueryService(authorization, repository);

    @Test
    void deniedAccessDoesNotReadCertifications() {
        when(authorization.requireAdmin()).thenThrow(new ApiException(ErrorCode.FORBIDDEN,
                org.springframework.http.HttpStatus.FORBIDDEN, "Access is denied."));
        assertThatThrownBy(service::pending).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.detail(UUID.randomUUID())).isInstanceOf(ApiException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void summariesDoNotExposePrivateDocumentReferences() {
        var id = UUID.randomUUID();
        var certification = new CertificationRepository.Certification(id, UUID.randomUUID(), "LCA_REPORT",
                "PENDING_REVIEW", null, null, LocalDate.of(2030, 1, 1), "private-id", "/private/file", null, null, null);
        when(repository.pending()).thenReturn(List.of(certification));
        var summary = service.pending().getFirst();
        assertThat(summary.id()).isEqualTo(id);
        assertThat(summary.toString()).doesNotContain("private-id", "/private/file");
    }
}
