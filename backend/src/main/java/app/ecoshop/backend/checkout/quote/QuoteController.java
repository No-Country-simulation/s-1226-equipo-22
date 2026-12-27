package app.ecoshop.backend.checkout.quote;

import app.ecoshop.backend.security.CurrentUserProvider;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/checkout")
public class QuoteController {
    private final QuoteService service;
    private final CurrentUserProvider users;
    private final QuoteRateLimiter limiter;

    public QuoteController(QuoteService service, CurrentUserProvider users, QuoteRateLimiter limiter) {
        this.service = service;
        this.users = users;
        this.limiter = limiter;
    }

    @PostMapping("/quote")
    public QuoteModels.Response quote(@RequestBody QuoteModels.Request body, HttpServletRequest request) {
        limiter.check(request.getRemoteAddr());
        if (body == null) {
            throw new QuoteFailure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "La solicitud es inválida.");
        }
        var user = body.shippingAddressId() == null ? null : users.requireCurrentUser();
        return service.quote(body, user);
    }
}
