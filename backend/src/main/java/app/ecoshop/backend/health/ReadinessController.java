package app.ecoshop.backend.health;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReadinessController {

    private final DatabaseProbe databaseProbe;

    public ReadinessController(DatabaseProbe databaseProbe) {
        this.databaseProbe = databaseProbe;
    }

    @GetMapping(path = "/health/ready", produces = MediaType.APPLICATION_JSON_VALUE)
    public HealthStatusResponse ready() {
        try {
            databaseProbe.ping();
        } catch (RuntimeException ex) {
            throw new ApiException(
                    ErrorCode.SERVICE_UNAVAILABLE,
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The database is not ready.");
        }
        return new HealthStatusResponse("UP");
    }
}
