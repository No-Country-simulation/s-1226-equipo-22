package app.ecoshop.backend.brand;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.security.AudienceValidator;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Pruebas de extremo a extremo del ticket #45 sobre PostgreSQL real: registro de empresa con
 * aprobación de plataforma, CRUD de productos en borrador, invariantes de publicación (§7.1),
 * membresía por invitación y ámbito de marca (§3.3, §3.4, §13.2, §13.3, §22).
 */
@SpringBootTest(properties = {"ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN"})
@AutoConfigureMockMvc
@Testcontainers
class BrandAdminCatalogIntegrationTest {

    private static final String ISSUER = "https://test-tenant.us.auth0.com/";
    private static final String AUDIENCE = "https://api.ecoshop.test";
    private static final SecretKey KEY = new SecretKeySpec(
            "ecoshop-test-signing-key-at-least-256-bits!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    private static final UUID CATEGORY = UUID.fromString("01a27c26-1400-7888-8000-000000000001");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate db;

    private static boolean seeded;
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

    @BeforeEach
    void seedCatalogFactors() throws Exception {
        if (seeded) return;
        Path sql = Path.of("..", "test-data", "load-and-verify-2026.1.sql").toAbsolutePath();
        String destination = "/tmp/load-and-verify-2026.1.sql";
        postgres.copyFileToContainer(MountableFile.forHostPath(sql), destination);
        var result = postgres.execInContainer("psql", "-U", postgres.getUsername(),
                "-d", postgres.getDatabaseName(), "-v", "ON_ERROR_STOP=1", "-f", destination);
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
        seeded = true;
    }

    @Test
    void registrationStaysPendingUntilPlatformApprovalAndPublishesWithImpact() throws Exception {
        String owner = tokenFor("auth0|brand-owner-a", "owner-a@ecoshop.test");
        registerProfile(owner);

        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Demo Uno\",\"description\":\"Empresa de prueba\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("marca-demo-uno"))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        UUID brandId = query("select id from brands where slug = 'marca-demo-uno'", UUID.class);

        mockMvc.perform(post("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Botella Demo Uno")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"));

        UUID productId = query("select id from products where slug = 'botella-demo-uno'", UUID.class);

        mockMvc.perform(put("/api/v1/brand/products/{id}/impact-inputs", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(impactInputsBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.origin_country").value("MX"))
                .andExpect(jsonPath("$.transport_mode").value("ROAD"));

        mockMvc.perform(put("/api/v1/brand/products/{id}/images", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"images\":[{\"file_id\":\"f1\",\"file_path\":\"/products/f1.png\","
                                + "\"width\":800,\"height\":800,\"alt\":\"Botella vista frontal\",\"position\":0}]}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/brand/products/{id}/skus", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku_code\":\"BOT-DEMO-1\",\"attributes\":{\"color\":\"verde\"},"
                                + "\"stock_on_hand\":10,\"active\":true,"
                                + "\"prices\":[{\"country\":\"MX\",\"currency\":\"MXN\",\"amount\":199.00}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.available_quantity").value(10));

        mockMvc.perform(put("/api/v1/brand/shipping-rates").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rates\":[{\"country\":\"MX\",\"amount\":80.00,\"free_over\":1000.00}]}"))
                .andExpect(status().isOk());

        // La marca aún no está aprobada: la publicación falla con la marca como incumplimiento.
        mockMvc.perform(post("/api/v1/brand/products/{id}/publish", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details[*].field", hasItem("brand_status")));

        approveBrand(brandId);

        mockMvc.perform(post("/api/v1/brand/products/{id}/publish", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(query("select count(*) from product_impact where product_id = ? and country = 'MX'",
                Integer.class, productId)).isEqualTo(1);
    }

    @Test
    void publishingIncompleteProductListsEveryViolation() throws Exception {
        String owner = tokenFor("auth0|brand-owner-b", "owner-b@ecoshop.test");
        registerProfile(owner);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Demo Dos\"}"))
                .andExpect(status().isCreated());
        UUID brandId = query("select id from brands where slug = 'marca-demo-dos'", UUID.class);
        approveBrand(brandId);

        mockMvc.perform(post("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Producto Incompleto")))
                .andExpect(status().isCreated());
        UUID productId = query("select id from products where slug = 'producto-incompleto'", UUID.class);

        mockMvc.perform(post("/api/v1/brand/products/{id}/publish", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details[*].field", hasItem("images")))
                .andExpect(jsonPath("$.error.details[*].field", hasItem("skus")))
                .andExpect(jsonPath("$.error.details[*].field", hasItem("shipping_rates")))
                .andExpect(jsonPath("$.error.details[*].field", hasItem("impact")));

        assertThat(query("select count(*) from products where id = ? and status = 'DRAFT'",
                Integer.class, productId)).isEqualTo(1);
    }

    @Test
    void invitationGrantsMembershipAndRejectsEmailMismatch() throws Exception {
        String owner = tokenFor("auth0|brand-owner-c", "owner-c@ecoshop.test");
        registerProfile(owner);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Demo Tres\"}"))
                .andExpect(status().isCreated());
        UUID brandId = query("select id from brands where slug = 'marca-demo-tres'", UUID.class);

        String invitedEmail = "manager-c@ecoshop.test";
        MvcResult invitation = mockMvc.perform(post("/api/v1/brand/members/invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + invitedEmail + "\",\"role\":\"MANAGER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andReturn();
        String token = field(invitation.getResponse().getContentAsString(), "token");
        assertThat(token).isNotBlank();

        // El token no se persiste en claro; solo su hash.
        assertThat(query("select count(*) from brand_invitations where brand_id = ? and token_hash = ?",
                Integer.class, brandId, token)).isZero();

        // Un correo distinto al invitado no puede aceptar.
        String stranger = tokenFor("auth0|brand-stranger-c", "stranger-c@ecoshop.test");
        registerProfile(stranger);
        mockMvc.perform(post("/api/v1/invitations/{token}/accept", token)
                        .header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("INVITATION_EMAIL_MISMATCH"));

        // El invitado acepta y pasa a operar sobre la marca.
        String invitee = tokenFor("auth0|brand-manager-c", invitedEmail);
        registerProfile(invitee);
        mockMvc.perform(post("/api/v1/invitations/{token}/accept", token)
                        .header(HttpHeaders.AUTHORIZATION, bearer(invitee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));

        mockMvc.perform(get("/api/v1/brand").header(HttpHeaders.AUTHORIZATION, bearer(invitee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("marca-demo-tres"));

        // La invitación ya aceptada no se puede reutilizar.
        mockMvc.perform(post("/api/v1/invitations/{token}/accept", token)
                        .header(HttpHeaders.AUTHORIZATION, bearer(invitee)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_BRAND_STATE"));
    }

    @Test
    void acceptingInvitationWhenAlreadyInAnotherBrandIsRejected() throws Exception {
        // La cuenta ya es propietaria de su propia marca.
        String member = tokenFor("auth0|brand-member-h", "member-h@ecoshop.test");
        registerProfile(member);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Miembro\"}"))
                .andExpect(status().isCreated());
        UUID ownBrand = query("select id from brands where slug = 'marca-miembro'", UUID.class);

        // Otra marca invita a la misma cuenta como MANAGER.
        String owner = tokenFor("auth0|brand-owner-h", "owner-h@ecoshop.test");
        registerProfile(owner);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Anfitriona\"}"))
                .andExpect(status().isCreated());
        UUID hostBrand = query("select id from brands where slug = 'marca-anfitriona'", UUID.class);
        MvcResult invitation = mockMvc.perform(post("/api/v1/brand/members/invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"member-h@ecoshop.test\",\"role\":\"MANAGER\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String token = field(invitation.getResponse().getContentAsString(), "token");

        // Coherencia con ownBrand(): no se admite una segunda marca por cuenta.
        mockMvc.perform(post("/api/v1/invitations/{token}/accept", token)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_BRAND_STATE"));

        assertThat(query("select count(*) from brand_members m join users u on u.id = m.user_id "
                + "where u.auth_subject = 'auth0|brand-member-h'", Integer.class)).isEqualTo(1);
        assertThat(query("select count(*) from brand_members m join users u on u.id = m.user_id "
                + "where u.auth_subject = 'auth0|brand-member-h' and m.brand_id = ?",
                Integer.class, hostBrand)).isZero();

        // La cuenta conserva el acceso a su propia marca.
        mockMvc.perform(get("/api/v1/brand").header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownBrand.toString()));
    }

    @Test
    void nonMembersAreDeniedAndPlatformAdminOperatesAnyBrand() throws Exception {
        String stranger = tokenFor("auth0|brand-outsider-d", "outsider-d@ecoshop.test");
        registerProfile(stranger);
        mockMvc.perform(get("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/admin/brands").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        String owner = tokenFor("auth0|brand-owner-d", "owner-d@ecoshop.test");
        registerProfile(owner);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Demo Cuatro\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Producto Cuatro")))
                .andExpect(status().isCreated());
        UUID productId = query("select id from products where slug = 'producto-cuatro'", UUID.class);

        String admin = tokenFor("auth0|platform-admin-d", "admin-d@ecoshop.test");
        registerProfile(admin);
        UUID adminId = query("select id from users where auth_subject = 'auth0|platform-admin-d'", UUID.class);
        db.update("update users set is_platform_admin = true where id = ?", adminId);

        mockMvc.perform(get("/api/v1/admin/products/{id}", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("producto-cuatro"));
    }

    @Test
    void platformAdminAndBrandMembersCanPreviewImpactOfAnyBrandProduct() throws Exception {
        String owner = tokenFor("auth0|brand-owner-i", "owner-i@ecoshop.test");
        registerProfile(owner);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Preview\"}"))
                .andExpect(status().isCreated());
        UUID brandId = query("select id from brands where slug = 'marca-preview'", UUID.class);
        approveBrand(brandId);

        mockMvc.perform(post("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Producto Preview")))
                .andExpect(status().isCreated());
        UUID productId = query("select id from products where slug = 'producto-preview'", UUID.class);
        completeProduct(owner, productId);

        // El PLATFORM_ADMIN gestiona los productos de cualquier marca (§13.2).
        String admin = tokenFor("auth0|platform-admin-i", "admin-i@ecoshop.test");
        registerProfile(admin);
        UUID adminId = query("select id from users where auth_subject = 'auth0|platform-admin-i'", UUID.class);
        db.update("update users set is_platform_admin = true where id = ?", adminId);

        mockMvc.perform(get("/api/v1/brand/products/{id}/impact-preview", productId)
                        .param("country", "MX")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.country").value("MX"))
                .andExpect(jsonPath("$.footprint_kg_co2e").exists());

        // La vista previa no persiste el resultado (§9.1).
        assertThat(query("select count(*) from product_impact where product_id = ?", Integer.class, productId))
                .isZero();

        // Un miembro de la propia marca también previsualiza.
        mockMvc.perform(get("/api/v1/brand/products/{id}/impact-preview", productId)
                        .param("country", "MX")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk());

        // Una cuenta ajena (ni miembro ni admin) no ve el producto.
        String outsider = tokenFor("auth0|brand-outsider-i", "outsider-i@ecoshop.test");
        registerProfile(outsider);
        mockMvc.perform(get("/api/v1/brand/products/{id}/impact-preview", productId)
                        .param("country", "MX")
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void activeProductKeepsVariantsPricesAndImagesEditableButNotEditorialFields() throws Exception {
        String owner = tokenFor("auth0|brand-owner-j", "owner-j@ecoshop.test");
        registerProfile(owner);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Activa\"}"))
                .andExpect(status().isCreated());
        UUID brandId = query("select id from brands where slug = 'marca-activa'", UUID.class);
        approveBrand(brandId);

        mockMvc.perform(post("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Producto Activo")))
                .andExpect(status().isCreated());
        UUID productId = query("select id from products where slug = 'producto-activo'", UUID.class);
        completeProduct(owner, productId);
        mockMvc.perform(post("/api/v1/brand/products/{id}/publish", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // El contenido editorial exige archivar el producto antes de editarlo (§7.1).
        mockMvc.perform(patch("/api/v1/brand/products/{id}", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Producto Activo Renombrado\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_PRODUCT_STATE"));

        // Variantes, precios e imágenes se siguen gestionando con el producto publicado.
        mockMvc.perform(post("/api/v1/brand/products/{id}/skus", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku_code\":\"ACT-2\",\"stock_on_hand\":3,\"active\":true,"
                                + "\"prices\":[{\"country\":\"MX\",\"currency\":\"MXN\",\"amount\":150.00}]}"))
                .andExpect(status().isCreated());

        UUID skuId = query("select id from product_skus where sku_code = 'ACT-2'", UUID.class);
        mockMvc.perform(put("/api/v1/brand/skus/{id}/prices", skuId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prices\":[{\"country\":\"MX\",\"currency\":\"MXN\",\"amount\":139.00}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prices[0].amount").exists());

        mockMvc.perform(put("/api/v1/brand/products/{id}/images", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"images\":[{\"file_id\":\"f2\",\"file_path\":\"/products/f2.png\","
                                + "\"alt\":\"Vista lateral\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images[0].alt").value("Vista lateral"));
    }

    @Test
    void draftDeletionSucceedsAndActiveDeletionIsRejected() throws Exception {
        String owner = tokenFor("auth0|brand-owner-e", "owner-e@ecoshop.test");
        registerProfile(owner);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Demo Cinco\"}"))
                .andExpect(status().isCreated());
        UUID brandId = query("select id from brands where slug = 'marca-demo-cinco'", UUID.class);
        approveBrand(brandId);

        mockMvc.perform(post("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Borrador Efimero")))
                .andExpect(status().isCreated());
        UUID draftId = query("select id from products where slug = 'borrador-efimero'", UUID.class);

        mockMvc.perform(delete("/api/v1/brand/products/{id}", draftId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/brand/products/{id}", draftId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/brand/products").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Producto Publicado")))
                .andExpect(status().isCreated());
        UUID publishedId = query("select id from products where slug = 'producto-publicado'", UUID.class);
        completeProduct(owner, publishedId);
        mockMvc.perform(post("/api/v1/brand/products/{id}/publish", publishedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(delete("/api/v1/brand/products/{id}", publishedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_PRODUCT_STATE"));
    }

    @Test
    void brandSlugIsUniqueGlobalAndImmutable() throws Exception {
        String first = tokenFor("auth0|brand-owner-f", "owner-f@ecoshop.test");
        registerProfile(first);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(first))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Global\",\"slug\":\"unico-global\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("unico-global"));

        mockMvc.perform(put("/api/v1/brand").header(HttpHeaders.AUTHORIZATION, bearer(first))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Global Renombrada\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Marca Global Renombrada"))
                .andExpect(jsonPath("$.slug").value("unico-global"));

        String second = tokenFor("auth0|brand-owner-g", "owner-g@ecoshop.test");
        registerProfile(second);
        mockMvc.perform(post("/api/v1/brand/registrations").header(HttpHeaders.AUTHORIZATION, bearer(second))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Otra Marca\",\"slug\":\"unico-global\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SLUG_ALREADY_EXISTS"));
    }

    // --- Utilidades ---

    private void approveBrand(UUID brandId) throws Exception {
        String admin = tokenFor("auth0|platform-admin-shared", "admin-shared@ecoshop.test");
        registerProfile(admin);
        UUID adminId = query("select id from users where auth_subject = 'auth0|platform-admin-shared'", UUID.class);
        db.update("update users set is_platform_admin = true where id = ?", adminId);
        mockMvc.perform(patch("/api/v1/admin/brands/{id}", brandId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    /** El sku_code es único global; se deriva de la parte aleatoria del UUID v7 para no repetirlo entre pruebas. */
    private void completeProduct(String token, UUID productId) throws Exception {
        String skuCode = "PUB-" + productId.toString().substring(24);
        mockMvc.perform(put("/api/v1/brand/products/{id}/impact-inputs", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(impactInputsBody()))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/brand/products/{id}/images", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"images\":[{\"file_id\":\"f1\",\"file_path\":\"/products/f1.png\","
                                + "\"alt\":\"Vista frontal\"}]}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/brand/products/{id}/skus", productId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku_code\":\"" + skuCode + "\",\"stock_on_hand\":5,\"active\":true,"
                                + "\"prices\":[{\"country\":\"MX\",\"currency\":\"MXN\",\"amount\":120.00}]}"))
                .andExpect(status().isCreated());
        mockMvc.perform(put("/api/v1/brand/shipping-rates").header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rates\":[{\"country\":\"MX\",\"amount\":80.00}]}"))
                .andExpect(status().isOk());
    }

    private void registerProfile(String token) throws Exception {
        mockMvc.perform(post("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());
    }

    private static String productBody(String name) {
        return "{\"name\":\"" + name + "\",\"category_id\":\"" + CATEGORY + "\"}";
    }

    private static String impactInputsBody() {
        return """
                {"materials":[{"material_code":"PET_VIRGIN","mass_kg":0.500}],
                 "packaging":[{"material_code":"CARDBOARD_VIRGIN","mass_kg":0.050}],
                 "origin_country":"MX","transport_mode":"ROAD","no_packaging":false}
                """;
    }

    private <T> T query(String sql, Class<T> type, Object... args) {
        return db.queryForObject(sql, type, args);
    }

    private static String field(String json, String name) {
        Matcher matcher = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String tokenFor(String subject, String email) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plus(Duration.ofMinutes(5)))
                .claim("https://ecoshop.app/email", email)
                .claim("https://ecoshop.app/email_verified", true)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
