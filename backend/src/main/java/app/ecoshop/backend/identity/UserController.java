package app.ecoshop.backend.identity;

import app.ecoshop.backend.security.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Perfil local del cliente autenticado (ARCHITECTURE §3.2).
 */
@RestController
@RequestMapping("/api/v1/me")
public class UserController {

    private final UserService userService;
    private final CurrentUserProvider currentUserProvider;

    public UserController(UserService userService, CurrentUserProvider currentUserProvider) {
        this.userService = userService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping
    public ProfileResponse upsert() {
        return ProfileResponse.from(userService.ensureProfile(currentUserProvider.requireCurrentUser()));
    }

    @GetMapping
    public ProfileResponse get() {
        return ProfileResponse.from(userService.ensureProfile(currentUserProvider.requireCurrentUser()));
    }

    @PatchMapping
    public ProfileResponse update(@Valid @RequestBody ProfileUpdateRequest request) {
        return ProfileResponse.from(
                userService.updateDisplayName(currentUserProvider.requireCurrentUser(), request.displayName()));
    }
}
