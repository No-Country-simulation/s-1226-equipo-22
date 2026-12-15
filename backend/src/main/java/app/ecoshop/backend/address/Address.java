package app.ecoshop.backend.address;

import java.time.Instant;
import java.util.UUID;

/**
 * Dirección postal del cliente, aislada por propietario (ARCHITECTURE §15.1, §17.3).
 */
public record Address(
        UUID id,
        UUID userId,
        String country,
        String recipientName,
        String line1,
        String line2,
        String city,
        String stateRegion,
        String postalCode,
        String phone,
        Instant createdAt,
        Instant updatedAt) {}
