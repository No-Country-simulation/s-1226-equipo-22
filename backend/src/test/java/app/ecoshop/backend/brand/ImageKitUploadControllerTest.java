package app.ecoshop.backend.brand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.security.CurrentUser;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

class ImageKitUploadControllerTest {
    private static final String PRIVATE_KEY = "private-test-key";

    @Test
    void signsShortLivedOneUseUploadAndKeepsPublicKeyFieldForImageKit() throws Exception {
        BrandAccess access = mock(BrandAccess.class);
        CurrentUserProvider identity = mock(CurrentUserProvider.class);
        User user = new User(UUID.randomUUID(), "auth|brand", "brand@example.test", true, "Brand", false,
                Instant.EPOCH, Instant.EPOCH);
        when(identity.requireCurrentUser()).thenReturn(new CurrentUser("auth|brand", "brand@example.test", true));
        when(access.user(any())).thenReturn(user);
        UUID brandId = UUID.randomUUID();
        when(access.ownBrand(user)).thenReturn(brandId);
        var controller = new ImageKitUploadController(access, identity, "public-test-key", PRIVATE_KEY, 300,
                Clock.fixed(Instant.ofEpochSecond(1_000), ZoneOffset.UTC));

        var response = controller.authenticate(new ImageKitUploadController.AuthRequest("PRODUCT_IMAGE", null));

        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(PRIVATE_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        String expected = HexFormat.of().formatHex(
                mac.doFinal((response.token() + response.expire()).getBytes(StandardCharsets.UTF_8)));
        assertEquals(1_300, response.expire());
        assertEquals(expected, response.signature());
        assertEquals("products", response.folder());
        assertEquals(5_242_880L, response.max_bytes());
        assertEquals("\"file.mime\" IN [\"image/jpeg\",\"image/png\",\"image/webp\",\"image/avif\"] AND \"file.size\" <= 5242880 AND \"request.folder\" : \"products\"",
                response.checks());

        var mapper = JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
        String json = mapper.writeValueAsString(response);
        org.junit.jupiter.api.Assertions.assertTrue(json.contains("\"publicKey\":\"public-test-key\""));
        org.junit.jupiter.api.Assertions.assertFalse(json.contains(PRIVATE_KEY));
        verify(access).ownBrand(user);
    }

    @Test
    void rejectsUnsupportedPurposeAndInvalidConfiguration() {
        BrandAccess access = mock(BrandAccess.class);
        CurrentUserProvider identity = mock(CurrentUserProvider.class);
        User admin = new User(UUID.randomUUID(), "auth|admin", "admin@example.test", true, "Admin", true,
                Instant.EPOCH, Instant.EPOCH);
        when(identity.requireCurrentUser()).thenReturn(new CurrentUser("auth|admin", "admin@example.test", true));
        when(access.user(any())).thenReturn(admin);
        var controller = new ImageKitUploadController(access, identity, "", "", 300, Clock.systemUTC());

        assertThrows(ApiException.class,
                () -> controller.authenticate(new ImageKitUploadController.AuthRequest("OTHER", null)));
        assertThrows(ApiException.class,
                () -> controller.authenticate(new ImageKitUploadController.AuthRequest("PRODUCT_IMAGE", null)));
    }
}
