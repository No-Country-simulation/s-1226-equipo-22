package app.ecoshop.backend.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * Perfil local del cliente, ligado a la identidad de Auth0 por {@code auth_subject} (ARCHITECTURE §15.1).
 */
public record User(
        UUID id,
        String authSubject,
        String email,
        boolean emailVerified,
        String displayName,
        boolean platformAdmin,
        Instant createdAt,
        Instant updatedAt) {}
