package app.ecoshop.backend.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración del emisor y la audiencia de Auth0 (ARCHITECTURE §13.1).
 */
@ConfigurationProperties(prefix = "ecoshop.auth0")
public record Auth0Properties(String issuerUri, String audience, String jwkSetUri) {}
