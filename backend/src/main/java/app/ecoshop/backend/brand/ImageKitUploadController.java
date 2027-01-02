package app.ecoshop.backend.brand;

import app.ecoshop.backend.security.CurrentUserProvider;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Short-lived ImageKit client upload credentials (ARCHITECTURE §14). */
@RestController
@RequestMapping("/api/v1/uploads")
public class ImageKitUploadController {
    private static final long MAX_UPLOAD_BYTES = 5_242_880L;
    private static final String[] ALLOWED_MIME_TYPES = {"image/jpeg", "image/png", "image/webp", "image/avif"};
    private static final String UPLOAD_CHECKS = "\"file.mime\" IN [\"image/jpeg\",\"image/png\",\"image/webp\",\"image/avif\"] AND \"file.size\" <= 5242880 AND \"request.folder\" : \"products\"";

    private final BrandAccess access;
    private final CurrentUserProvider currentUser;
    private final String publicKey;
    private final String privateKey;
    private final long ttlSeconds;
    private final Clock clock;

    @Autowired
    public ImageKitUploadController(BrandAccess access, CurrentUserProvider currentUser,
            @Value("${IMAGEKIT_PUBLIC_KEY:}") String publicKey,
            @Value("${IMAGEKIT_PRIVATE_KEY:}") String privateKey,
            @Value("${IMAGEKIT_UPLOAD_AUTH_TTL_SECONDS:300}") long ttlSeconds) {
        this(access, currentUser, publicKey, privateKey, ttlSeconds, Clock.systemUTC());
    }

    ImageKitUploadController(BrandAccess access, CurrentUserProvider currentUser, String publicKey,
            String privateKey, long ttlSeconds, Clock clock) {
        this.access = access;
        this.currentUser = currentUser;
        this.publicKey = publicKey;
        this.privateKey = privateKey;
        this.ttlSeconds = ttlSeconds;
        this.clock = clock;
    }

    @PostMapping("/auth")
    @ResponseStatus(HttpStatus.OK)
    public AuthResponse authenticate(@RequestBody(required = false) AuthRequest request) {
        if (request == null || !"PRODUCT_IMAGE".equals(request.purpose())) {
            throw BrandAccess.invalid("purpose debe ser PRODUCT_IMAGE.");
        }
        var user = access.user(currentUser.requireCurrentUser());
        if (request.product_id() == null) {
            if (!user.platformAdmin()) access.ownBrand(user);
        } else {
            access.productBrand(user, request.product_id());
        }
        if (publicKey == null || publicKey.isBlank() || privateKey == null || privateKey.isBlank()
                || ttlSeconds < 1 || ttlSeconds >= 3600) {
            throw new app.ecoshop.backend.error.ApiException(
                    app.ecoshop.backend.error.ErrorCode.SERVICE_UNAVAILABLE,
                    HttpStatus.SERVICE_UNAVAILABLE, "Image upload is not configured.");
        }

        String token = UUID.randomUUID().toString();
        long expire = clock.instant().getEpochSecond() + ttlSeconds;
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(privateKey.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            String signature = HexFormat.of().formatHex(mac.doFinal((token + expire).getBytes(StandardCharsets.UTF_8)));
            return new AuthResponse(token, expire, signature, publicKey, "products", MAX_UPLOAD_BYTES,
                    ALLOWED_MIME_TYPES, UPLOAD_CHECKS);
        } catch (Exception exception) {
            throw new app.ecoshop.backend.error.ApiException(
                    app.ecoshop.backend.error.ErrorCode.SERVICE_UNAVAILABLE,
                    HttpStatus.SERVICE_UNAVAILABLE, "Image upload is not configured.");
        }
    }

    public record AuthRequest(String purpose, UUID product_id) {}

    public record AuthResponse(String token, long expire, String signature, @JsonProperty("publicKey") String publicKey, String folder,
            long max_bytes, String[] allowed_mime_types, String checks) {}
}
