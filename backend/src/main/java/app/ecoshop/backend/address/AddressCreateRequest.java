package app.ecoshop.backend.address;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de creación de una dirección (ARCHITECTURE §17.3).
 */
public record AddressCreateRequest(
        String country,
        @NotBlank @Size(max = 120) String recipientName,
        @NotBlank @Size(max = 200) String line1,
        @Size(max = 200) String line2,
        @NotBlank @Size(max = 120) String city,
        @NotBlank @Size(max = 120) String stateRegion,
        @NotBlank @Size(max = 20) String postalCode,
        @NotBlank @Size(max = 30) String phone) {}
