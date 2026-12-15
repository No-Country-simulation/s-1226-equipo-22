package app.ecoshop.backend.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.security.AudienceValidator;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Pruebas de extremo a extremo del ticket #7: identidad CUSTOMER con JWT de Auth0,
 * autorización por propiedad de direcciones y auditoría, sobre el contexto completo
 * con PostgreSQL real (ARCHITECTURE §3.2, §13, §17.3, §22).
 */
@SpringBootTest(properties = {"ecoshop.demo.country=MEXICO", "ecoshop.demo.currency=MXN"})
@AutoConfigureMockMvc
@Testcontainers
class IdentityAuthorizationIntegrationTest {

    private static final String ISSUER = "https://test-tenant.us.auth0.com/";
    private static final String AUDIENCE = "https://api.ecoshop.test";
    private static final SecretKey KEY = new SecretKeySpec(
            "ecoshop-test-signing-key-at-least-256-bits!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final JwtEncoder encoder = NimbusJwtEncoder.withSecretKey(KEY).build();

    @TestConfiguration
    static class TestJwtConfig {

        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(KEY).build();
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                    JwtValidators.createDefaultWithIssuer(ISSUER), new AudienceValidator(AUDIENCE)));
            return decoder;
        }
    }

    // --- Autenticación ---

    @Test
    void authenticatedEndpointWithoutTokenReturnsUnauthenticatedEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.error.request_id").exists());
    }

    @Test
    void expiredTokenReturnsUnauthenticatedEnvelope() throws Exception {
        String token = tokenAt(Instant.now().minus(Duration.ofMinutes(5)));

        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void publicCatalogPathIsReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/ping"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
    }

    // --- Perfil ---

    @Test
    void profileUpsertIsIdempotentAcrossRepeatedCalls() throws Exception {
        String subject = "auth0|customer-upsert";
        String token = tokenFor(subject, "customer@ecoshop.test", true);

        mockMvc.perform(post("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("customer@ecoshop.test"))
                .andExpect(jsonPath("$.email_verified").value(true))
                .andExpect(jsonPath("$.id").exists());

        UUID id = userId(subject);
        assertThat(id).isNotNull();

        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));

        Integer rows = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM users WHERE auth_subject = ?", Integer.class, subject);
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void updatingDisplayNamePersistsAndWritesAudit() throws Exception {
        String subject = "auth0|customer-update";
        String token = tokenFor(subject, "update@ecoshop.test", true);

        mockMvc.perform(post("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"display_name\": \"Ada Lovelace\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.display_name").value("Ada Lovelace"));

        UUID id = userId(subject);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT display_name FROM users WHERE id = ?", String.class, id))
                .isEqualTo("Ada Lovelace");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM audit_log WHERE actor_id = ? AND action = 'PROFILE_UPDATED'",
                        Integer.class,
                        id))
                .isEqualTo(1);
    }

    @Test
    void blankDisplayNameReturnsInvalidRequest() throws Exception {
        String token = tokenFor("auth0|customer-blank", "blank@ecoshop.test", true);

        mockMvc.perform(patch("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"display_name\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    // --- Direcciones ---

    @Test
    void addressLifecycleEnforcesOwnershipCountryAndAudits() throws Exception {
        String ownerSubject = "auth0|address-owner";
        String ownerToken = tokenFor(ownerSubject, "owner@ecoshop.test", true);
        String createBody = """
                {
                  "country": "MEXICO",
                  "recipient_name": "Ada Lovelace",
                  "line1": "1 Main Street",
                  "city": "CDMX",
                  "state_region": "CDMX",
                  "postal_code": "01000",
                  "phone": "5555555555"
                }
                """;

        mockMvc.perform(post("/api/v1/me/addresses")
                        .header(HttpHeaders.AUTHORIZATION, bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.country").value("MEXICO"))
                .andExpect(jsonPath("$.recipient_name").value("Ada Lovelace"))
                .andExpect(jsonPath("$.line2").doesNotExist());

        mockMvc.perform(get("/api/v1/me/addresses").header(HttpHeaders.AUTHORIZATION, bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        UUID addressId = addressIdFor(ownerSubject);
        UUID ownerId = userId(ownerSubject);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM audit_log WHERE actor_id = ? AND action = 'ADDRESS_CREATED'",
                        Integer.class,
                        ownerId))
                .isEqualTo(1);

        // Un tercero autenticado no puede borrar la dirección de otro usuario; responde 404 sin revelar existencia.
        String intruderToken = tokenFor("auth0|address-intruder", "intruder@ecoshop.test", true);
        mockMvc.perform(delete("/api/v1/me/addresses/{id}", addressId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(intruderToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ADDRESS_NOT_FOUND"));

        // Una dirección inexistente responde 404.
        mockMvc.perform(delete("/api/v1/me/addresses/{id}", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, bearer(ownerToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ADDRESS_NOT_FOUND"));

        // El dueño puede borrarla.
        mockMvc.perform(delete("/api/v1/me/addresses/{id}", addressId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(ownerToken)))
                .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM addresses WHERE id = ?", Integer.class, addressId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM audit_log WHERE actor_id = ? AND action = 'ADDRESS_DELETED'",
                        Integer.class,
                        ownerId))
                .isEqualTo(1);
    }

    @Test
    void addressWithCountryOutsideTheDemoScopeReturnsUnprocessableEntity() throws Exception {
        String token = tokenFor("auth0|address-country", "country@ecoshop.test", true);
        String body = """
                {
                  "country": "NARNIA",
                  "recipient_name": "Ada Lovelace",
                  "line1": "1 Main Street",
                  "city": "CDMX",
                  "state_region": "CDMX",
                  "postal_code": "01000",
                  "phone": "5555555555"
                }
                """;

        mockMvc.perform(post("/api/v1/me/addresses")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("COUNTRY_NOT_ENABLED"));
    }

    // --- Utilidades ---

    private String tokenFor(String subject, String email, boolean emailVerified) {
        return tokenAt(subject, email, emailVerified, Instant.now().plus(Duration.ofMinutes(5)));
    }

    private String tokenAt(Instant expiresAt) {
        return tokenAt("auth0|expired", "expired@ecoshop.test", true, expiresAt);
    }

    private String tokenAt(String subject, String email, boolean emailVerified, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(subject)
                .issuedAt(expiresAt.minus(Duration.ofMinutes(5)))
                .expiresAt(expiresAt)
                .claim("https://ecoshop.app/email", email)
                .claim("https://ecoshop.app/email_verified", emailVerified)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private UUID userId(String authSubject) {
        List<UUID> ids = jdbcTemplate.queryForList(
                "SELECT id FROM users WHERE auth_subject = ?", UUID.class, authSubject);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private UUID addressIdFor(String authSubject) {
        return jdbcTemplate.queryForObject(
                """
                SELECT a.id FROM addresses a
                  JOIN users u ON u.id = a.user_id
                 WHERE u.auth_subject = ?
                """,
                UUID.class,
                authSubject);
    }
}
