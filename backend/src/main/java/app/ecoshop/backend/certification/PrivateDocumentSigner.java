package app.ecoshop.backend.certification;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class PrivateDocumentSigner {
    private final String endpoint;
    private final String key;
    private final Clock clock;

    @Autowired
    public PrivateDocumentSigner(@Value("${IMAGEKIT_URL_ENDPOINT:}") String endpoint,
            @Value("${IMAGEKIT_PRIVATE_KEY:}") String key) {
        this(endpoint, key, Clock.systemUTC());
    }

    PrivateDocumentSigner(String endpoint, String key, Clock clock) {
        this.endpoint = endpoint;
        this.key = key;
        this.clock = clock;
    }

    public String sign(String path) {
        try {
            URI base = URI.create(endpoint);
            if (!"https".equalsIgnoreCase(base.getScheme()) || base.getHost() == null || base.getUserInfo() != null
                    || base.getQuery() != null || base.getFragment() != null || key == null || key.isBlank()
                    || path == null || !path.startsWith("/") || path.contains("..") || path.contains("//")
                    || path.contains("\\") || path.contains("?") || path.contains("#") || path.contains("%")) {
                throw new IllegalArgumentException();
            }
            String relative = new URI(null, null, path, null).getRawPath().substring(1);
            long expires = clock.instant().getEpochSecond() + 300;
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            String signature = HexFormat.of().formatHex(mac.doFinal((relative + expires).getBytes(StandardCharsets.UTF_8)));
            return endpoint.replaceAll("/+$", "") + "/" + relative + "?ik-t=" + expires + "&ik-s=" + signature;
        } catch (Exception ex) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE,
                    "Private document signing is unavailable.");
        }
    }
}
