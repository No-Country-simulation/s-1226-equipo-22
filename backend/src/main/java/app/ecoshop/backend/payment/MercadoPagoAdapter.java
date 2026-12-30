package app.ecoshop.backend.payment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Adaptador del puerto de pagos sobre la API pública de Mercado Pago (ARCHITECTURE §10, §18.2).
 *
 * <p>Checkout Pro con redirección: solo se crean preferencias y se consultan pagos; los datos de
 * tarjeta nunca tocan nuestros sistemas. La creación de preferencias y los reembolsos viajan con una
 * clave de idempotencia estable, de modo que una repetición nunca duplica efectos. Las lecturas se
 * reintentan una vez ante timeout, fallo de conexión o 5xx; cualquier fallo definitivo se propaga como
 * {@link PaymentProviderException} para que el llamador responda {@code 502 PAYMENT_PROVIDER_ERROR}.
 */
@Component
public class MercadoPagoAdapter implements PaymentProvider {

    private static final long WEBHOOK_TIMESTAMP_TOLERANCE_SECONDS = 300;

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoAdapter.class);
    private static final String DEFAULT_BASE_URL = "https://api.mercadopago.com";
    private static final String AUTHORIZATION = "Authorization";
    private static final String IDEMPOTENCY_HEADER = "X-Idempotency-Key";

    private final PaymentProperties properties;
    private final RestClient client;

    public MercadoPagoAdapter(PaymentProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        int timeoutSeconds = Math.max(1, properties.timeoutSeconds());
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        this.client = builder.requestFactory(factory).build();
    }

    @Override
    public CheckoutResult createCheckout(CheckoutRequest request) {
        requireConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", checkoutItems(request));
        body.put("external_reference", request.externalReference());
        if (hasText(properties.notificationUrl())) {
            body.put("notification_url", properties.notificationUrl() + "?country=" + request.country());
        }
        Map<String, Object> backUrls = backUrls(request.externalReference());
        if (!backUrls.isEmpty()) {
            body.put("back_urls", backUrls);
        }
        if (hasText(request.buyerEmail())) {
            body.put("payer", Map.of("email", request.buyerEmail()));
        }
        if (request.expiresAt() != null) {
            body.put("expires", true);
            body.put("expiration_date_from", Instant.now().toString());
            body.put("expiration_date_to", request.expiresAt().toString());
        }

        ResponseEntity<PreferenceResponse> entity = post(
                "/checkout/preferences", request.externalReference(), body, PreferenceResponse.class);
        PreferenceResponse preference = entity.getBody();
        if (preference == null || !hasText(preference.id())) {
            throw new PaymentProviderException("Mercado Pago returned an invalid preference");
        }
        String redirectUrl = firstNonBlank(preference.sandboxInitPoint(), preference.initPoint());
        if (!hasText(redirectUrl)) {
            throw new PaymentProviderException("Mercado Pago did not return a redirect URL");
        }
        return new CheckoutResult(preference.id(), redirectUrl);
    }

    @Override
    public Payment getPayment(String providerPaymentId) {
        requireConfigured();
        if (!hasText(providerPaymentId)) {
            throw new PaymentProviderException("A payment identifier is required");
        }
        PaymentResponse payment = read(
                "/v1/payments/" + providerPaymentId, PaymentResponse.class);
        if (payment == null || payment.id() == null) {
            throw new PaymentProviderException("Mercado Pago returned an invalid payment");
        }
        return new Payment(String.valueOf(payment.id()), payment.status(), method(payment),
                money(payment.transactionAmount()), payment.externalReference(), instant(payment.dateLastUpdated()));
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        requireConfigured();
        if (!hasText(request.providerPaymentId()) || !hasText(request.idempotencyKey())) {
            throw new PaymentProviderException("A payment identifier and an idempotency key are required");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        if (hasText(request.amount())) {
            body.put("amount", request.amount());
        }
        ResponseEntity<RefundResponse> entity = post(
                "/v1/payments/" + request.providerPaymentId() + "/refunds",
                request.idempotencyKey(), body, RefundResponse.class);
        RefundResponse refund = entity.getBody();
        if (refund == null || refund.id() == null) {
            throw new PaymentProviderException("Mercado Pago returned an invalid refund");
        }
        return new RefundResult(String.valueOf(refund.id()), refund.status());
    }

    @Override
    public boolean verifyWebhook(WebhookRequest request) {
        String secret = properties.webhookSecret();
        if (!hasText(secret) || request == null || !hasText(request.signature())
                || !hasText(request.dataId()) || !hasText(request.requestId())) {
            return false;
        }
        String timestamp = null;
        String hash = null;
        for (String part : request.signature().split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            if ("ts".equals(pair[0])) {
                timestamp = pair[1];
            } else if ("v1".equals(pair[0])) {
                hash = pair[1];
            }
        }
        if (!hasText(timestamp) || !hasText(hash)) {
            return false;
        }
        try {
            long signedAt = Long.parseLong(timestamp);
            long now = Instant.now().getEpochSecond();
            if (signedAt < now - WEBHOOK_TIMESTAMP_TOLERANCE_SECONDS
                    || signedAt > now + WEBHOOK_TIMESTAMP_TOLERANCE_SECONDS) {
                return false;
            }
        } catch (NumberFormatException ex) {
            return false;
        }
        String manifest = "id:" + request.dataId() + ";request-id:" + request.requestId()
                + ";ts:" + timestamp + ";";
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(expected, hexToBytes(hash));
        } catch (Exception ex) {
            log.error("Webhook signature verification failed: {}", ex.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Búsqueda de pagos por referencia externa, usada por la tarea de vencimiento antes de liberar una
     * reserva (ARCHITECTURE §11.3). El identificador del pedido es la referencia externa de la preferencia.
     */
    List<PaymentResponse> searchPayments(String externalReference) {
        requireConfigured();
        PaymentSearchResponse search = read(
                "/v1/payments/search?external_reference=" + externalReference, PaymentSearchResponse.class);
        return search == null || search.results() == null ? List.of() : search.results();
    }

    @Override
    public List<Payment> findPayments(String externalReference) {
        return searchPayments(externalReference).stream()
                .map(payment -> new Payment(String.valueOf(payment.id()), payment.status(), method(payment),
                        money(payment.transactionAmount()), payment.externalReference(), instant(payment.dateLastUpdated())))
                .toList();
    }

    /**
     * Los ítems de la preferencia suman exactamente {@code request.amount()} (ARCHITECTURE §3.5, §10.3):
     * a los productos se les agrega una línea de envío por la diferencia, de modo que Mercado Pago cobre
     * el mismo total que {@code orders.total} y nunca un importe inferior al confirmado.
     */
    private List<Map<String, Object>> checkoutItems(CheckoutRequest request) {
        List<Map<String, Object>> items = new ArrayList<>();
        BigDecimal itemsSum = BigDecimal.ZERO;
        int index = 0;
        for (CheckoutItem item : request.items()) {
            BigDecimal unitPrice = new BigDecimal(item.unitPrice());
            itemsSum = itemsSum.add(unitPrice.multiply(BigDecimal.valueOf(item.quantity())));
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", request.externalReference() + "-" + index++);
            entry.put("title", item.title());
            entry.put("quantity", item.quantity());
            entry.put("unit_price", unitPrice);
            entry.put("currency_id", request.currency());
            items.add(entry);
        }
        BigDecimal shipping = new BigDecimal(request.amount()).subtract(itemsSum);
        if (shipping.signum() > 0) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", request.externalReference() + "-shipping");
            entry.put("title", "Envío");
            entry.put("quantity", 1);
            entry.put("unit_price", shipping);
            entry.put("currency_id", request.currency());
            items.add(entry);
        }
        return items;
    }

    private Map<String, Object> backUrls(String externalReference) {
        if (!hasText(properties.backUrlBase())) {
            return Map.of();
        }
        String url = properties.backUrlBase() + "?order=" + externalReference;
        Map<String, Object> urls = new LinkedHashMap<>();
        urls.put("success", url);
        urls.put("pending", url);
        urls.put("failure", url);
        return urls;
    }

    private <T> T read(String path, Class<T> type) {
        RestClientException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                ResponseEntity<T> entity = client.get().uri(baseUrl() + path)
                        .header(AUTHORIZATION, "Bearer " + properties.accessToken())
                        .retrieve()
                        .toEntity(type);
                return entity.getBody();
            } catch (ResourceAccessException | HttpServerErrorException ex) {
                last = ex;
                if (attempt == 0) {
                    log.warn("Mercado Pago read failed, retrying once: {}", describe(ex));
                }
            }
        }
        throw new PaymentProviderException("Mercado Pago read failed: " + describe(last), last);
    }

    private <T> ResponseEntity<T> post(String path, String idempotencyKey, Object body, Class<T> type) {
        try {
            return client.post().uri(baseUrl() + path)
                    .header(AUTHORIZATION, "Bearer " + properties.accessToken())
                    .header(IDEMPOTENCY_HEADER, idempotencyKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toEntity(type);
        } catch (HttpClientErrorException ex) {
            // 4xx: el proveedor rechazó la operación sin crear efectos; se puede compensar el pedido.
            log.error("Mercado Pago request to {} rejected: {}", path, describe(ex));
            throw new PaymentProviderException("Mercado Pago request rejected: " + describe(ex), ex,
                    PaymentProviderException.Failure.DEFINITIVE);
        } catch (HttpMessageConversionException | RestClientException ex) {
            // Timeout, error de conexión, 5xx o respuesta ilegible: el efecto es ambiguo y se conserva
            // el pedido para reintentar con la misma Idempotency-Key (ARCHITECTURE §18.3.6).
            log.error("Mercado Pago request to {} failed: {}", path, describe(ex));
            throw new PaymentProviderException("Mercado Pago request failed: " + describe(ex), ex,
                    PaymentProviderException.Failure.AMBIGUOUS);
        }
    }

    private String baseUrl() {
        String base = hasText(properties.baseUrl()) ? properties.baseUrl() : DEFAULT_BASE_URL;
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private static String method(PaymentResponse payment) {
        String type = firstNonBlank(payment.paymentTypeId(), payment.paymentMethodId());
        return type == null ? null : type.toUpperCase(java.util.Locale.ROOT);
    }

    private static String money(BigDecimal amount) {
        return amount == null ? null : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private void requireConfigured() {
        if (!properties.configured()) {
            throw new PaymentProviderException("Mercado Pago credentials are not configured");
        }
    }

    private static String describe(Throwable throwable) {
        if (throwable == null) {
            return "unknown error";
        }
        if (throwable instanceof ResourceAccessException && isTimeout(throwable)) {
            return "timeout";
        }
        if (throwable instanceof HttpClientErrorException ex) {
            return "HTTP " + ex.getStatusCode().value();
        }
        if (throwable instanceof HttpServerErrorException ex) {
            return "HTTP " + ex.getStatusCode().value();
        }
        return throwable.getClass().getSimpleName();
    }

    private static boolean isTimeout(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private static byte[] hexToBytes(String hex) {
        int length = hex.length();
        if (length % 2 != 0) {
            return new byte[0];
        }
        byte[] bytes = new byte[length / 2];
        for (int i = 0; i < length; i += 2) {
            bytes[i / 2] = (byte) Integer.parseInt(hex.substring(i, i + 2), 16);
        }
        return bytes;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String firstNonBlank(String first, String second) {
        return hasText(first) ? first : (hasText(second) ? second : null);
    }

    record PreferenceResponse(String id, String initPoint, String sandboxInitPoint) {}

    record PaymentResponse(
            Long id,
            String status,
            String paymentMethodId,
            String paymentTypeId,
            BigDecimal transactionAmount,
            OffsetDateTime dateOfExpiration,
            String externalReference,
            OffsetDateTime dateLastUpdated) {
        PaymentResponse(Long id, String status, String paymentMethodId, String paymentTypeId,
                BigDecimal transactionAmount, OffsetDateTime dateOfExpiration, String externalReference) {
            this(id, status, paymentMethodId, paymentTypeId, transactionAmount, dateOfExpiration,
                    externalReference, null);
        }
    }

    record PaymentSearchResponse(List<PaymentResponse> results) {}

    record RefundResponse(Long id, String status) {}
}
