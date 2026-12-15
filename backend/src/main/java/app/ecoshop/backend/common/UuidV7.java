package app.ecoshop.backend.common;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Genera identificadores UUID v7 (RFC 9562): ordenables por tiempo de creación (ARCHITECTURE §15).
 */
public final class UuidV7 {

    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {}

    public static UUID generate() {
        byte[] randomBytes = new byte[10];
        RANDOM.nextBytes(randomBytes);

        long timestamp = System.currentTimeMillis() & 0xFFFFFFFFFFFFL;
        long randomA = ((randomBytes[0] & 0xFFL) << 8) | (randomBytes[1] & 0xFFL);
        long mostSignificantBits = (timestamp << 16) | (0x7L << 12) | (randomA & 0x0FFFL);

        long randomB = 0L;
        for (int index = 2; index < randomBytes.length; index++) {
            randomB = (randomB << 8) | (randomBytes[index] & 0xFFL);
        }
        long leastSignificantBits = 0x8000000000000000L | (randomB & 0x3FFFFFFFFFFFFFFFL);
        return new UUID(mostSignificantBits, leastSignificantBits);
    }
}
