package app.ecoshop.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Ejercita el {@link JwtDecoder} real construido por {@link SecurityConfig} contra un JWKS servido en
 * memoria con una clave RSA (RS256). Verifica la lectura de {@code jwk-set-uri}, la verificación de firma
 * asimétrica y la validación de emisor y audiencia (ARCHITECTURE §13.1, issue #7).
 */
class SecurityConfigJwtDecoderTest {

    private static final String ISSUER = "https://test-tenant.us.auth0.com/";
    private static final String AUDIENCE = "https://api.ecoshop.test";
    private static final String KEY_ID = "test-signing-key";

    private HttpServer server;
    private String jwkSetUri;
    private JwtEncoder encoder;

    @BeforeEach
    void startJwksServer() throws Exception {
        RSAKey rsaKey = new RSAKeyGenerator(2048).keyID(KEY_ID).generate();
        encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
        byte[] body = new JWKSet(rsaKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/.well-known/jwks.json", exchange -> writeJwkSet(exchange, body));
        server.start();
        jwkSetUri = "http://127.0.0.1:" + server.getAddress().getPort() + "/.well-known/jwks.json";
    }

    @AfterEach
    void stopJwksServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void acceptsRs256TokenSignedByTheJwksKey() {
        String token = token(ISSUER, List.of(AUDIENCE), Instant.now().plus(Duration.ofMinutes(5)));

        Jwt jwt = decoder().decode(token);

        assertThat(jwt.getSubject()).isEqualTo("auth0|rs256");
    }

    @Test
    void rejectsTokenWithUnexpectedAudience() {
        String token = token(
                ISSUER, List.of("https://someone-else.example"), Instant.now().plus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenFromUnexpectedIssuer() {
        String token = token(
                "https://other-tenant.us.auth0.com/", List.of(AUDIENCE), Instant.now().plus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(JwtException.class);
    }

    private JwtDecoder decoder() {
        return new SecurityConfig().jwtDecoder(new Auth0Properties(ISSUER, AUDIENCE, jwkSetUri));
    }

    private String token(String issuer, List<String> audience, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(audience)
                .subject("auth0|rs256")
                .issuedAt(expiresAt.minus(Duration.ofMinutes(5)))
                .expiresAt(expiresAt)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(KEY_ID).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static void writeJwkSet(HttpExchange exchange, byte[] body) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(body);
        }
    }
}
