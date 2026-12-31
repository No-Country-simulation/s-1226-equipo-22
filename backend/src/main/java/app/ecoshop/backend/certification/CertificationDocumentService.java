package app.ecoshop.backend.certification;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CertificationDocumentService {
    private final PlatformAuthorization platform;
    private final CurrentUserProvider identity;
    private final UserRepository users;
    private final CertificationRepository certifications;
    private final PrivateDocumentSigner signer;
    private final JdbcTemplate db;

    public CertificationDocumentService(PlatformAuthorization platform, CurrentUserProvider identity, UserRepository users,
            CertificationRepository certifications, PrivateDocumentSigner signer, JdbcTemplate db) {
        this.platform = platform;
        this.identity = identity;
        this.users = users;
        this.certifications = certifications;
        this.signer = signer;
        this.db = db;
    }

    @Transactional(readOnly = true)
    public String adminDocument(UUID id) {
        platform.requireAdmin();
        return sign(find(id));
    }

    @Transactional(readOnly = true)
    public String brandDocument(UUID id) {
        var current = identity.requireCurrentUser();
        var user = users.findByAuthSubject(current.subject()).orElseThrow(() ->
                new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied."));
        var certification = find(id);
        Boolean member = db.queryForObject("""
                select exists(select 1 from brand_members where brand_id = ? and user_id = ?
                  and role in ('OWNER', 'MANAGER'))
                """, Boolean.class, certification.brandId(), user.id());
        if (!Boolean.TRUE.equals(member)) throw new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied.");
        return sign(certification);
    }

    private CertificationRepository.Certification find(UUID id) {
        return certifications.find(id, false).orElseThrow(() ->
                new ApiException(ErrorCode.CERTIFICATION_NOT_FOUND, HttpStatus.NOT_FOUND, "Certification not found."));
    }

    private String sign(CertificationRepository.Certification certification) {
        if (certification.documentFileId() == null || certification.documentPath() == null) {
            throw new ApiException(ErrorCode.CERTIFICATION_NOT_FOUND, HttpStatus.NOT_FOUND, "Document not found.");
        }
        return signer.sign(certification.documentPath());
    }
}
