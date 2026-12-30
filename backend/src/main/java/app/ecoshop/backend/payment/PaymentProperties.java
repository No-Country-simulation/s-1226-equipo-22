package app.ecoshop.backend.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Credenciales y URLs del proveedor de pagos (ARCHITECTURE §10.2, §10.3).
 *
 * <p>El checkout solo se habilita cuando existen credenciales de prueba; si {@code accessToken} está
 * vacío, el endpoint responde {@code 503 SERVICE_UNAVAILABLE} (el Backend no expone compras en una
 * configuración incompleta). {@code notificationUrl} y {@code backUrlBase} son opcionales: si están
 * vacías, esos campos se omiten de la preferencia.
 */
@ConfigurationProperties(prefix = "ecoshop.payment")
public record PaymentProperties(
        String accessToken,
        String webhookSecret,
        String baseUrl,
        String notificationUrl,
        String backUrlBase,
        int timeoutSeconds) {

    public boolean configured() {
        return accessToken != null && !accessToken.isBlank();
    }
}
