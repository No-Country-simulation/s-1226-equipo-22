package app.ecoshop.backend.security;

/**
 * Identidad autenticada resuelta desde el JWT de Auth0.
 */
public record CurrentUser(String subject, String email, boolean emailVerified) {}
