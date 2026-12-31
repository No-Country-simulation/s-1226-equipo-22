package app.ecoshop.backend.certification;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUserProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class PlatformAuthorization {
    private final CurrentUserProvider currentUser;
    private final UserRepository users;

    public PlatformAuthorization(CurrentUserProvider currentUser, UserRepository users) {
        this.currentUser = currentUser;
        this.users = users;
    }

    public User requireAdmin() {
        var identity = currentUser.requireCurrentUser();
        var user = users.findByAuthSubject(identity.subject()).orElseThrow(() ->
                new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied."));
        if (!user.platformAdmin()) {
            throw new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied.");
        }
        return user;
    }
}
