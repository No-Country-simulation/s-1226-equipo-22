package app.ecoshop.backend.health;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LivenessController {

    @GetMapping(path = "/health/live", produces = MediaType.APPLICATION_JSON_VALUE)
    public HealthStatusResponse live() {
        return new HealthStatusResponse("UP");
    }
}
