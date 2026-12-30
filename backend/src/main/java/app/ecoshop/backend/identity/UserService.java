package app.ecoshop.backend.identity;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.security.CurrentUser;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Mantiene el perfil local CUSTOMER a partir de la identidad de Auth0 (ARCHITECTURE §3.2, §13).
 */
@Service
public class UserService {

    private final UserRepository userRepository;
    private final AuditService auditService;

    public UserService(UserRepository userRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    /**
     * Crea o actualiza el perfil local de forma idempotente a partir de la identidad autenticada.
     */
    @Transactional
    public User ensureProfile(CurrentUser currentUser) {
        return userRepository
                .findByAuthSubject(currentUser.subject())
                .map(existing -> synchronizeIdentity(existing, currentUser))
                .orElseGet(() -> createProfile(currentUser));
    }

    @Transactional(readOnly = true)
    public User getProfile(CurrentUser currentUser) {
        return userRepository
                .findByAuthSubject(currentUser.subject())
                .orElseThrow(() -> new ApiException(
                        ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "The profile was not found."));
    }

    @Transactional(readOnly = true)
    public java.util.Optional<User> findProfile(CurrentUser currentUser) {
        return userRepository.findByAuthSubject(currentUser.subject());
    }

    @Transactional
    public User updateDisplayName(CurrentUser currentUser, String displayName) {
        User user = ensureProfile(currentUser);
        userRepository.updateDisplayName(user.id(), displayName);
        auditService.record(user.id(), "PROFILE_UPDATED", "USER", user.id(), Map.of("field", "display_name"));
        return userRepository.findById(user.id()).orElseThrow();
    }

    private User synchronizeIdentity(User existing, CurrentUser currentUser) {
        String email = currentUser.email();
        boolean identityChanged =
                email != null && (!Objects.equals(existing.email(), email) || existing.emailVerified() != currentUser.emailVerified());
        if (!identityChanged) {
            return existing;
        }
        userRepository.updateIdentity(existing.id(), email, currentUser.emailVerified());
        return userRepository.findById(existing.id()).orElseThrow();
    }

    private User createProfile(CurrentUser currentUser) {
        if (!StringUtils.hasText(currentUser.email())) {
            throw new ApiException(
                    ErrorCode.INVALID_REQUEST,
                    HttpStatus.BAD_REQUEST,
                    "The identity does not include an email address.");
        }
        UUID id = UuidV7.generate();
        boolean created = userRepository
                        .insertIfAbsent(id, currentUser.subject(), currentUser.email(), currentUser.emailVerified())
                > 0;
        User user = userRepository
                .findByAuthSubject(currentUser.subject())
                .orElseGet(() -> {
                    userRepository.reactivateByAuthSubject(
                            currentUser.subject(), currentUser.email(), currentUser.emailVerified());
                    return userRepository.findByAuthSubject(currentUser.subject()).orElseThrow();
                });
        if (created) {
            auditService.record(user.id(), "PROFILE_CREATED", "USER", user.id(), Map.of());
        }
        return user;
    }
}
