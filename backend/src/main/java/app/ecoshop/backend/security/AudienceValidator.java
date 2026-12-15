package app.ecoshop.backend.security;

import java.util.List;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.StringUtils;

/**
 * Valida que el JWT incluya la audiencia configurada de Auth0 (ARCHITECTURE §13.1).
 * Si no hay audiencia configurada, se rechaza el token (fail-closed).
 */
public final class AudienceValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error MISSING_AUDIENCE =
            new OAuth2Error("invalid_token", "The required audience is missing", null);

    private static final OAuth2Error MISSING_CONFIGURATION =
            new OAuth2Error("invalid_token", "The required audience is not configured", null);

    private final String audience;

    public AudienceValidator(String audience) {
        this.audience = audience;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        if (!StringUtils.hasText(audience)) {
            return OAuth2TokenValidatorResult.failure(MISSING_CONFIGURATION);
        }
        List<String> audiences = token.getAudience();
        if (audiences != null && audiences.contains(audience)) {
            return OAuth2TokenValidatorResult.success();
        }
        return OAuth2TokenValidatorResult.failure(MISSING_AUDIENCE);
    }
}
