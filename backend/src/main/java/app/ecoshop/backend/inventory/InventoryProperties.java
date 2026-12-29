package app.ecoshop.backend.inventory;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ecoshop.inventory")
public record InventoryProperties(int reservationTtlMinutes) {}
