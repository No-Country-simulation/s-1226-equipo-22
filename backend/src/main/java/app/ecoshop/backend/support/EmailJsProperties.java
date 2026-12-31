package app.ecoshop.backend.support;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ecoshop.email.emailjs")
public record EmailJsProperties(String serviceId, String templateId, String publicKey, String privateKey) {
    @Override
    public String toString() {
        return "EmailJsProperties[redacted]";
    }
}
