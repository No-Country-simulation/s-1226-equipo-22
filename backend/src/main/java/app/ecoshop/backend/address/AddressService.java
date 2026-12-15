package app.ecoshop.backend.address;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.security.CurrentUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Direcciones propias del cliente. Aplica el país habilitado y la autorización por propiedad
 * (ARCHITECTURE §3.6, §17.3).
 */
@Service
public class AddressService {

    private final AddressRepository addressRepository;
    private final UserService userService;
    private final AuditService auditService;
    private final DemoProperties demoProperties;

    public AddressService(
            AddressRepository addressRepository,
            UserService userService,
            AuditService auditService,
            DemoProperties demoProperties) {
        this.addressRepository = addressRepository;
        this.userService = userService;
        this.auditService = auditService;
        this.demoProperties = demoProperties;
    }

    @Transactional
    public Address create(CurrentUser currentUser, AddressCreateRequest request) {
        User user = userService.ensureProfile(currentUser);
        String country = resolveCountry(request.country());
        UUID id = UuidV7.generate();
        addressRepository.insert(
                id,
                user.id(),
                country,
                request.recipientName(),
                request.line1(),
                request.line2(),
                request.city(),
                request.stateRegion(),
                request.postalCode(),
                request.phone());
        Address address = addressRepository.findById(id).orElseThrow();
        auditService.record(user.id(), "ADDRESS_CREATED", "ADDRESS", address.id(), Map.of("country", country));
        return address;
    }

    public List<Address> list(CurrentUser currentUser) {
        User user = userService.ensureProfile(currentUser);
        return addressRepository.findByUserId(user.id());
    }

    @Transactional
    public void delete(CurrentUser currentUser, UUID addressId) {
        User user = userService.ensureProfile(currentUser);
        Address address = addressRepository
                .findById(addressId)
                .orElseThrow(() -> new ApiException(
                        ErrorCode.ADDRESS_NOT_FOUND, HttpStatus.NOT_FOUND, "The address was not found."));
        if (!address.userId().equals(user.id())) {
            throw new ApiException(
                    ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "The address does not belong to the user.");
        }
        addressRepository.deleteById(addressId);
        auditService.record(user.id(), "ADDRESS_DELETED", "ADDRESS", addressId, Map.of());
    }

    private String resolveCountry(String requested) {
        String enabledCountry = demoProperties.country();
        if (!StringUtils.hasText(requested)) {
            return enabledCountry;
        }
        if (!enabledCountry.equalsIgnoreCase(requested)) {
            throw new ApiException(
                    ErrorCode.COUNTRY_NOT_ENABLED,
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "The country is not enabled for the demo.");
        }
        return enabledCountry;
    }
}
