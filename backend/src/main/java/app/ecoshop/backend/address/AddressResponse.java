package app.ecoshop.backend.address;

import java.time.Instant;
import java.util.UUID;

/**
 * Representación pública de una dirección.
 */
public record AddressResponse(
        UUID id,
        String country,
        String recipientName,
        String line1,
        String line2,
        String city,
        String stateRegion,
        String postalCode,
        String phone,
        Instant createdAt,
        Instant updatedAt) {

    static AddressResponse from(Address address) {
        return new AddressResponse(
                address.id(),
                address.country(),
                address.recipientName(),
                address.line1(),
                address.line2(),
                address.city(),
                address.stateRegion(),
                address.postalCode(),
                address.phone(),
                address.createdAt(),
                address.updatedAt());
    }
}
