package app.ecoshop.backend.support;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class EmailJSEmailAdapter implements EmailPort {
    private final EmailJsProperties properties;
    private final ObjectMapper json;
    private final HttpClient http;
    private final URI endpoint;
    @Autowired
    public EmailJSEmailAdapter(EmailJsProperties properties, ObjectMapper json) {
        this(properties, json, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                URI.create("https://api.emailjs.com/api/v1.0/email/send"));
    }
    EmailJSEmailAdapter(EmailJsProperties properties, ObjectMapper json, HttpClient http, URI endpoint) {
        this.properties = properties;
        this.json = json;
        this.http = http;
        this.endpoint = endpoint;
    }
    public boolean configured() {
        return !blank(properties.serviceId()) && !blank(properties.templateId())
                && !blank(properties.publicKey()) && !blank(properties.privateKey());
    }
    @Override
    public void send(Message message) {
        if (!configured()) throw new EmailDeliveryException(EmailDeliveryException.Kind.CONFIGURATION, null);
        if (message == null || blank(message.recipient()) || blank(message.subject()) || blank(message.body()))
            throw new EmailDeliveryException(EmailDeliveryException.Kind.PERMANENT, null);
        Map<String, Object> payload = new HashMap<>();
        payload.put("service_id", properties.serviceId());
        payload.put("template_id", properties.templateId());
        payload.put("user_id", properties.publicKey());
        payload.put("accessToken", properties.privateKey());
        payload.put("template_params", Map.of("to_email", message.recipient(), "subject", message.subject(), "message", message.body()));
        var request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.discarding());
            int status = response.statusCode();
            if (status == 200) return;
            Long retry = response.headers().firstValue("Retry-After").flatMap(value -> {
                try { return java.util.Optional.of(Long.parseLong(value)); }
                catch (NumberFormatException ex) { return java.util.Optional.empty(); }
            }).orElse(null);
            var kind = status == 429 ? EmailDeliveryException.Kind.TRANSIENT
                    : status >= 500 || status == 408 ? EmailDeliveryException.Kind.UNCERTAIN : EmailDeliveryException.Kind.PERMANENT;
            throw new EmailDeliveryException(kind, retry);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new EmailDeliveryException(EmailDeliveryException.Kind.UNCERTAIN, null);
        } catch (IOException ex) {
            throw new EmailDeliveryException(EmailDeliveryException.Kind.UNCERTAIN, null);
        }
    }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
