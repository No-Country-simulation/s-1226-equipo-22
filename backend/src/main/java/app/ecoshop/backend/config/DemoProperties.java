package app.ecoshop.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * País y moneda del alcance de demo (ARCHITECTURE §17).
 */
@ConfigurationProperties(prefix = "ecoshop.demo")
public record DemoProperties(String country, String currency) {}
