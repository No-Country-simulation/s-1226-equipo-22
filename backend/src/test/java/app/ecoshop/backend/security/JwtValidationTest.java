package app.ecoshop.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Verifica la validación del JWT de Auth0: firma, emisor, audiencia y expiración (ARCHITECTURE §13).
 * Usa un decodificador equivalente al construido en {@link SecurityConfig} (JWKS → clave simétrica de prueba).
 */
class JwtValidationTest {

    private static final String ISSUER = "https://test-tenant.us.auth0.com/";
    private static final String AUDIENCE = "https://api.ecoshop.test";
    private static final SecretKey KEY = new SecretKeySpec(
            "ecoshop-test-signing-key-at-least-256-bits!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");

    private final JwtEncoder encoder = NimbusJwtEncoder.withSecretKey(KEY).build();

    private JwtDecoder decoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(KEY).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(ISSUER), new AudienceValidator(AUDIENCE)));
        return decoder;
    }

    private String token(JwtEncoder signer, String issuer, List<String> audience, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(audience)
                .subject("auth0|abc123")
                .issuedAt(expiresAt.minus(Duration.ofMinutes(5)))
                .expiresAt(expiresAt)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return signer.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    @Test
    void acceptsTokenWithValidSignatureIssuerAudienceAndExpiry() {
        String token = token(encoder, ISSUER, List.of(AUDIENCE), Instant.now().plus(Duration.ofMinutes(5)));

        Jwt jwt = decoder().decode(token);

        assertThat(jwt.getSubject()).isEqualTo("auth0|abc123");
    }

    @Test
    void rejectsExpiredToken() {
        String token = token(encoder, ISSUER, List.of(AUDIENCE), Instant.now().minus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenFromUnexpectedIssuer() {
        String token = token(encoder, "https://other-tenant.us.auth0.com/", List.of(AUDIENCE), Instant.now().plus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenWithoutConfiguredAudience() {
        String token = token(encoder, ISSUER, List.of("https://someone-else.example"), Instant.now().plus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        SecretKey otherKey = new SecretKeySpec(
                "another-signing-key-that-is-not-trusted!!!!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        JwtEncoder otherSigner = NimbusJwtEncoder.withSecretKey(otherKey).build();
        String token = token(otherSigner, ISSUER, List.of(AUDIENCE), Instant.now().plus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(JwtException.class);
    }
}
