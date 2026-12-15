package app.ecoshop.backend.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * Representación pública del perfil del cliente.
 */
public record ProfileResponse(
        UUID id,
        String email,
        boolean emailVerified,
        String displayName,
        Instant createdAt,
        Instant updatedAt) {

    static ProfileResponse from(User user) {
        return new ProfileResponse(
                user.id(), user.email(), user.emailVerified(), user.displayName(), user.createdAt(), user.updatedAt());
    }
}
