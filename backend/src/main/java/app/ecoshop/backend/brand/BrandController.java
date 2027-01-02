package app.ecoshop.backend.brand;

import app.ecoshop.backend.brand.BrandModels.BrandRegistration;
import app.ecoshop.backend.brand.BrandModels.BrandUpdate;
import app.ecoshop.backend.brand.BrandModels.BrandView;
import app.ecoshop.backend.brand.BrandModels.InvitationCreate;
import app.ecoshop.backend.brand.BrandModels.InvitationView;
import app.ecoshop.backend.brand.BrandModels.MembersView;
import app.ecoshop.backend.brand.BrandModels.RatesRequest;
import app.ecoshop.backend.brand.BrandModels.ShippingRateView;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Perfil de marca, registro, tarifas de envío e invitaciones (ARCHITECTURE §3.3, §13.2, §13.3).
 */
@RestController
@RequestMapping("/api/v1/brand")
public class BrandController {

    private final BrandProfileService profiles;
    private final BrandShippingRateService shippingRates;
    private final BrandMemberService members;
    private final CurrentUserProvider currentUser;

    public BrandController(BrandProfileService profiles, BrandShippingRateService shippingRates,
            BrandMemberService members, CurrentUserProvider currentUser) {
        this.profiles = profiles;
        this.shippingRates = shippingRates;
        this.members = members;
        this.currentUser = currentUser;
    }

    @PostMapping("/registrations")
    @ResponseStatus(HttpStatus.CREATED)
    public BrandView register(@RequestBody BrandRegistration request) {
        return profiles.register(currentUser.requireCurrentUser(), request);
    }

    @GetMapping
    public BrandView get() {
        return profiles.get(currentUser.requireCurrentUser());
    }

    @PutMapping
    public BrandView update(@RequestBody BrandUpdate request) {
        return profiles.update(currentUser.requireCurrentUser(), request);
    }

    @GetMapping("/shipping-rates")
    public List<ShippingRateView> listRates() {
        return shippingRates.list(currentUser.requireCurrentUser());
    }

    @PutMapping("/shipping-rates")
    public List<ShippingRateView> replaceRates(@RequestBody RatesRequest request) {
        var current = currentUser.requireCurrentUser();
        return shippingRates.replace(current, request == null ? null : request.rates());
    }

    @GetMapping("/members")
    public MembersView members() {
        return members.members(currentUser.requireCurrentUser());
    }

    @PostMapping("/members/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationView invite(@RequestBody InvitationCreate request) {
        return members.invite(currentUser.requireCurrentUser(), request);
    }
}
