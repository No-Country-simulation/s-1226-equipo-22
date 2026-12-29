package app.ecoshop.backend.agent;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Verificación de Cloudflare Turnstile en el primer mensaje del chat (ARCHITECTURE §4.2).
 * Llama al endpoint {@code siteverify} con el secreto del Backend; el navegador nunca conoce el
 * secreto ni habla con Cloudflare en nombre del servidor. Falla en cerrado: sin secreto configurado,
 * sin token, con respuesta negativa o con error de red, el captcha se considera no superado.
 */
@Component
public class TurnstileVerifier {

    private static final Logger log = LoggerFactory.getLogger(TurnstileVerifier.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final AgentProperties properties;
    private final RestClient client;

    public TurnstileVerifier(AgentProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(TIMEOUT);
        this.client = builder.requestFactory(factory).build();
    }

    /** Devuelve {@code true} solo cuando Cloudflare confirma que el token del widget es válido. */
    public boolean verify(String token, String remoteIp) {
        if (token == null || token.isBlank() || properties.getTurnstileSecret().isBlank()) {
            return false;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("secret", properties.getTurnstileSecret());
        form.add("response", token);
        if (remoteIp != null && !remoteIp.isBlank()) {
            form.add("remoteip", remoteIp);
        }
        try {
            TurnstileResponse response = client.post()
                    .uri(properties.getTurnstileVerifyUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(TurnstileResponse.class);
            return response != null && response.success();
        } catch (RestClientException ex) {
            log.warn("Turnstile siteverify no disponible: {}", ex.getClass().getSimpleName());
            return false;
        }
    }

    /** Respuesta de {@code siteverify}; {@code error-codes} solo se usa para diagnóstico. */
    private record TurnstileResponse(boolean success, @JsonProperty("error-codes") List<String> errorCodes) {}
}
