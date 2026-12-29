package app.ecoshop.backend.agent;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Sesión firmada del chat (ARCHITECTURE §4.2). Tras validar Turnstile en el primer mensaje, el Backend
 * emite un token opaco firmado con HMAC-SHA256 sobre {@code sessionSecret} y con una vigencia de 30
 * minutos; los mensajes siguientes lo usan en lugar del captcha. El navegador lo trata como opaco.
 *
 * <p>Formato: {@code base64url(sessionId + ":" + epochSeconds) + "." + base64url(HMAC-SHA256)}. Sin
 * {@code sessionSecret} configurado, la emisión y la verificación fallan en cerrado.
 */
@Component
public class AgentSessionToken {

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final String ALGORITHM = "HmacSHA256";

    private final AgentProperties properties;

    public AgentSessionToken(AgentProperties properties) {
        this.properties = properties;
    }

    /** Firma un token vigente para el identificador de sesión dado (renueva la vigencia de 30 minutos). */
    public String issue(String sessionId) {
        long expiresAt = Instant.now()
                .plus(Duration.ofMinutes(properties.getSessionTtlMinutes()))
                .getEpochSecond();
        String payload = sessionId + ":" + expiresAt;
        return ENCODER.encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + "." + ENCODER.encodeToString(sign(payload));
    }

    /**
     * Verifica la firma y la vigencia del token. Devuelve el identificador de sesión cuando es válido,
     * o vacío si está ausente, mal formado, alterado o expirado.
     */
    public Optional<String> verify(String token) {
        if (token == null || token.isBlank() || properties.getSessionSecret().isBlank()) {
            return Optional.empty();
        }
        int separator = token.indexOf('.');
        if (separator <= 0 || separator == token.length() - 1) {
            return Optional.empty();
        }
        String payload;
        byte[] provided;
        try {
            payload = new String(DECODER.decode(token.substring(0, separator)), StandardCharsets.UTF_8);
            provided = DECODER.decode(token.substring(separator + 1));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(sign(payload), provided)) {
            return Optional.empty();
        }
        int colon = payload.lastIndexOf(':');
        if (colon <= 0 || colon == payload.length() - 1) {
            return Optional.empty();
        }
        long expiresAt;
        try {
            expiresAt = Long.parseLong(payload.substring(colon + 1));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
        if (expiresAt < Instant.now().getEpochSecond()) {
            return Optional.empty();
        }
        return Optional.of(payload.substring(0, colon));
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(properties.getSessionSecret().getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo firmar la sesión del agente", ex);
        }
    }
}
