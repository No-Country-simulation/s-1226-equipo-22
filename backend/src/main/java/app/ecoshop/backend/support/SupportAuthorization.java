package app.ecoshop.backend.support;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class SupportAuthorization {
    private final CurrentUserProvider identity;
    private final UserRepository users;
    public SupportAuthorization(CurrentUserProvider identity, UserRepository users) {
        this.identity = identity;
        this.users = users;
    }
    public UUID requireAdmin() {
        var current = identity.requireCurrentUser();
        var user = users.findByAuthSubject(current.subject()).orElseThrow(this::denied);
        if (!user.platformAdmin()) throw denied();
        return user.id();
    }
    private ApiException denied() {
        return new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Access is denied.");
    }
}
