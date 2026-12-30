package app.ecoshop.backend.security;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Resuelve la identidad del token actual para los controladores autenticados (ARCHITECTURE §13).
 * Los claims de correo personalizados los añade una Action de Auth0 (§13.1).
 */
@Component
public class CurrentUserProvider {

    public static final String EMAIL_CLAIM = "https://ecoshop.app/email";
    public static final String EMAIL_VERIFIED_CLAIM = "https://ecoshop.app/email_verified";

    public CurrentUser requireCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED, HttpStatus.UNAUTHORIZED, "Authentication is required.");
        }
        return new CurrentUser(jwt.getSubject(), resolveEmail(jwt), resolveEmailVerified(jwt));
    }

    /**
     * Autoriza las operaciones CUSTOMER según ARCHITECTURE §13.2: toda identidad autenticada
     * tiene el rol CUSTOMER; los roles administrativos son adicionales y no lo reemplazan.
     */
    public CurrentUser requireCustomer() {
        return requireCurrentUser();
    }

    private static String resolveEmail(Jwt jwt) {
        String email = jwt.getClaimAsString(EMAIL_CLAIM);
        return email != null ? email : jwt.getClaimAsString("email");
    }

    private static boolean resolveEmailVerified(Jwt jwt) {
        Boolean verified = jwt.getClaimAsBoolean(EMAIL_VERIFIED_CLAIM);
        if (verified == null) {
            verified = jwt.getClaimAsBoolean("email_verified");
        }
        return Boolean.TRUE.equals(verified);
    }
}
