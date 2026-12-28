package app.ecoshop.backend.catalog;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class BuildKeyVerifier {
    private final byte[] expected;
    private final boolean configured;

    public BuildKeyVerifier(CatalogProperties properties) {
        String key = properties.buildKey();
        if (key == null || key.isBlank()) {
            configured = false;
            expected = new byte[32];
            new SecureRandom().nextBytes(expected);
        } else {
            configured = true;
            expected = sha256(key);
        }
    }

    public void require(String presented) {
        byte[] actual = sha256(presented == null ? "" : presented);
        boolean matches = MessageDigest.isEqual(expected, actual);
        if (!configured || !matches) {
            throw new CatalogFailure(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "No autorizado.");
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no está disponible.", exception);
        }
    }
}
