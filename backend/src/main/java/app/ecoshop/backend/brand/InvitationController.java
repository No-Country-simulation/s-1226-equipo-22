package app.ecoshop.backend.brand;

import app.ecoshop.backend.brand.BrandModels.InvitationAcceptance;
import app.ecoshop.backend.security.CurrentUserProvider;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Aceptación de invitaciones de marca (ARCHITECTURE §3.3, §13.3). Cualquier persona autenticada
 * con el correo invitado puede aceptarla; el token llega en la ruta.
 */
@RestController
public class InvitationController {

    private final BrandMemberService members;
    private final CurrentUserProvider currentUser;

    public InvitationController(BrandMemberService members, CurrentUserProvider currentUser) {
        this.members = members;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/v1/invitations/{token}/accept")
    public InvitationAcceptance accept(@PathVariable String token) {
        return members.accept(currentUser.requireCurrentUser(), token);
    }
}
