package app.ecoshop.backend.brand;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.brand.BrandModels.BrandCreated;
import app.ecoshop.backend.brand.BrandModels.BrandView;
import app.ecoshop.backend.brand.BrandModels.InvitationAcceptance;
import app.ecoshop.backend.brand.BrandModels.InvitationView;
import app.ecoshop.backend.brand.BrandModels.ProductView;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.error.GlobalExceptionHandler;
import app.ecoshop.backend.error.RequestIdFilter;
import app.ecoshop.backend.security.CurrentUser;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Contrato HTTP del catálogo administrativo de marcas y productos (ARCHITECTURE §3.3, §3.4, §22). */
@WebMvcTest(controllers = {BrandController.class, BrandProductController.class, BrandAdminController.class,
        InvitationController.class})
@Import({RequestIdFilter.class, GlobalExceptionHandler.class})
class BrandCatalogControllerTest {

    private static final UUID BRAND = UUID.fromString("0192f3a1-1111-7000-8000-000000000001");
    private static final UUID PRODUCT = UUID.fromString("0192f3a1-2222-7000-8000-000000000002");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private BrandProfileService profiles;
    @MockitoBean private BrandProductService products;
    @MockitoBean private BrandShippingRateService shippingRates;
    @MockitoBean private BrandMemberService members;
    @MockitoBean private BrandAdminService brands;
    @MockitoBean private CurrentUserProvider users;

    private static BrandView brand(String status) {
        return new BrandView(BRAND, "marca-demo", "Marca Demo", null, null, null, status, Instant.now(), Instant.now());
    }

    @Test
    void brandRegistrationReturns201WithSnakeCaseBody() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|owner", "owner@ecoshop.test", true));
        when(profiles.register(any(), any())).thenReturn(brand("PENDING_APPROVAL"));

        mockMvc.perform(post("/api/v1/brand/registrations")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Marca Demo\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.slug").value("marca-demo"))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.created_at").exists());
    }

    @Test
    void publishFailureReturnsProductValidationFailedWithDetails() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|owner", "owner@ecoshop.test", true));
        when(products.publish(any(), eq(PRODUCT))).thenThrow(new ApiException(
                ErrorCode.PRODUCT_VALIDATION_FAILED, HttpStatus.BAD_REQUEST, "El producto no cumple las invariantes.",
                List.of(Map.of("field", "images", "message", "Se requiere al menos una imagen."))));

        mockMvc.perform(post("/api/v1/brand/products/{id}/publish", PRODUCT))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details[0].field").value("images"));
    }

    @Test
    void deleteDraftReturns204AndDelegatesToTheScope() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|owner", "owner@ecoshop.test", true));

        mockMvc.perform(delete("/api/v1/brand/products/{id}", PRODUCT))
                .andExpect(status().isNoContent());

        verify(products).delete(any(), eq(PRODUCT));
    }

    @Test
    void missingSessionReturnsUnauthenticatedEnvelope() throws Exception {
        when(users.requireCurrentUser()).thenThrow(
                new ApiException(ErrorCode.UNAUTHENTICATED, HttpStatus.UNAUTHORIZED, "Authentication is required."));

        mockMvc.perform(get("/api/v1/brand/members"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void platformAdminBrandCreationReturnsCreatedBrandAndOwnerInvitation() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|admin", "admin@ecoshop.test", true));
        when(brands.create(any(), any())).thenReturn(new BrandCreated(brand("ACTIVE"),
                new InvitationView(UUID.randomUUID(), "owner@ecoshop.test", "OWNER", "plain-token", Instant.now())));

        mockMvc.perform(post("/api/v1/admin/brands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Marca Demo\",\"owner_email\":\"owner@ecoshop.test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.brand.status").value("ACTIVE"))
                .andExpect(jsonPath("$.owner_invitation.role").value("OWNER"))
                .andExpect(jsonPath("$.owner_invitation.token").value("plain-token"));
    }

    @Test
    void acceptingAnInvitationReturnsTheGrantedRole() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|member", "member@ecoshop.test", true));
        when(members.accept(any(), eq("token-1"))).thenReturn(new InvitationAcceptance(BRAND, "MANAGER"));

        mockMvc.perform(post("/api/v1/invitations/{token}/accept", "token-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brand_id").value(BRAND.toString()))
                .andExpect(jsonPath("$.role").value("MANAGER"));
    }

    @Test
    void productCreateReturns201WithDraftStatus() throws Exception {
        when(users.requireCurrentUser()).thenReturn(new CurrentUser("auth|owner", "owner@ecoshop.test", true));
        when(products.create(any(CurrentUser.class), any(BrandModels.ProductCreate.class)))
                .thenReturn(new ProductView(PRODUCT, BRAND, null, "producto-uno",
                "Producto Uno", null, "DRAFT", null, null, false, null, List.of(), List.of(), List.of(),
                Instant.now(), Instant.now()));

        mockMvc.perform(post("/api/v1/brand/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Producto Uno\",\"category_id\":\"0192f3a1-3333-7000-8000-000000000003\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.brand_id").value(BRAND.toString()))
                .andExpect(jsonPath("$.no_packaging").value(false));
    }
}
