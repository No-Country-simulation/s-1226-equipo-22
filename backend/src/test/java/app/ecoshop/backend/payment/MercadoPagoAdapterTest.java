package app.ecoshop.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptador del puerto de pagos sobre la API pública de Mercado Pago (ARCHITECTURE §10, §18.2).
 *
 * <p>Ejercita el HTTP real contra un servidor en memoria: cabeceras de autenticación e idempotencia,
 * mapeo de respuestas (snake_case), reintento único ante 5xx y verificación de la firma del webhook.
 */
class MercadoPagoAdapterTest {

    private static final String WEBHOOK_SECRET = "webhook-secret";

    private HttpServer server;
    private String baseUrl;
    private MercadoPagoAdapter adapter;
    private final List<Recorded> calls = Collections.synchronizedList(new ArrayList<>());

    private record Recorded(String path, String method, String authorization, String idempotencyKey, String body) {}

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        adapter = new MercadoPagoAdapter(properties(baseUrl), builderWithSnakeCase());
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void createCheckoutSendsTheOrderAsIdempotencyKeyAndUsesTheSandboxUrl() {
        route("/checkout/preferences", 201,
                "{\"id\":\"pref-1\",\"init_point\":\"https://mp/pref-1\",\"sandbox_init_point\":\"https://sandbox.mp/pref-1\"}");

        var result = adapter.createCheckout(checkoutRequest());

        assertThat(result.preferenceId()).isEqualTo("pref-1");
        assertThat(result.redirectUrl()).isEqualTo("https://sandbox.mp/pref-1");
        assertThat(calls).hasSize(1);
        assertThat(calls.getFirst().method()).isEqualTo("POST");
        assertThat(calls.getFirst().authorization()).isEqualTo("Bearer TEST-TOKEN");
        assertThat(calls.getFirst().idempotencyKey()).isEqualTo("order-1");
        assertThat(calls.getFirst().body())
                .contains("\"external_reference\":\"order-1\"")
                .contains("\"unit_price\":349.00")
                .contains("\"currency_id\":\"MXN\"")
                .contains("\"title\":\"Envío\"")
                .contains("\"unit_price\":80.00");
    }

    @Test
    void createCheckoutSumsShippingSoThePreferenceMatchesTheOrderTotal() throws Exception {
        route("/checkout/preferences", 201, "{\"id\":\"pref-1\",\"init_point\":\"https://mp/pref-1\"}");

        adapter.createCheckout(checkoutRequest());

        var node = JsonMapper.builder().build().readTree(calls.getFirst().body());
        double sum = 0;
        for (var item : node.get("items")) {
            sum += item.get("unit_price").asDouble() * item.get("quantity").asInt();
        }

        // Los ítems de la preferencia (productos + envío) suman exactamente el total del pedido (778.00).
        assertThat(node.get("items")).hasSize(2);
        assertThat(sum).isEqualTo(778.00);
    }

    @Test
    void createCheckoutFailsWhenTheProviderOmitsThePreferenceId() {
        route("/checkout/preferences", 201, "{\"init_point\":\"https://mp/x\"}");

        assertThatThrownBy(() -> adapter.createCheckout(checkoutRequest()))
                .isInstanceOf(PaymentProviderException.class);
    }

    @Test
    void getPaymentMapsStatusAmountAndMethod() {
        route("/v1/payments/123", 200,
                "{\"id\":123,\"status\":\"approved\",\"payment_method_id\":\"visa\","
                        + "\"payment_type_id\":\"credit_card\",\"transaction_amount\":778.00,"
                        + "\"external_reference\":\"0192f3a1-4444-7000-8000-000000000004\","
                        + "\"date_last_updated\":\"2026-12-30T12:00:00.000-04:00\"}");

        var payment = adapter.getPayment("123");

        assertThat(payment.providerPaymentId()).isEqualTo("123");
        assertThat(payment.providerStatus()).isEqualTo("approved");
        assertThat(payment.method()).isEqualTo("CREDIT_CARD");
        assertThat(payment.amount()).isEqualTo("778.00");
        assertThat(payment.externalReference()).isEqualTo("0192f3a1-4444-7000-8000-000000000004");
        assertThat(payment.providerUpdatedAt()).isEqualTo(Instant.parse("2026-12-30T16:00:00Z"));
    }

    @Test
    void getPaymentRetriesOnceOnServerError() {
        var attempts = new AtomicInteger();
        server.createContext("/v1/payments/200", exchange -> {
            record(exchange);
            if (attempts.incrementAndGet() == 1) {
                respond(exchange, 500, "{\"error\":\"temporary\"}");
            } else {
                respond(exchange, 200, "{\"id\":200,\"status\":\"pending\"}");
            }
        });

        var payment = adapter.getPayment("200");

        assertThat(payment.providerStatus()).isEqualTo("pending");
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void refundPostsWithItsOwnIdempotencyKey() {
        route("/v1/payments/123/refunds", 201, "{\"id\":55,\"status\":\"approved\"}");

        var result = adapter.refund(new PaymentProvider.RefundRequest("123", "778.00", "refund-key"));

        assertThat(result.providerRefundId()).isEqualTo("55");
        assertThat(result.providerStatus()).isEqualTo("approved");
        assertThat(calls.getFirst().idempotencyKey()).isEqualTo("refund-key");
    }

    @Test
    void unconfiguredAdapterFailsFast() {
        var unconfigured = new MercadoPagoAdapter(
                new PaymentProperties(null, null, baseUrl, null, null, 5), builderWithSnakeCase());

        assertThatThrownBy(() -> unconfigured.getPayment("123"))
                .isInstanceOf(PaymentProviderException.class);
    }

    @Test
    void verifyWebhookAcceptsTheProviderSignatureAndRejectsTampering() throws Exception {
        String dataId = "123456";
        String requestId = "req-1";
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String signature = "ts=" + timestamp + ",v1=" + hmac(dataId, requestId, timestamp);

        assertThat(adapter.verifyWebhook(new PaymentProvider.WebhookRequest(dataId, requestId, signature))).isTrue();
        assertThat(adapter.verifyWebhook(new PaymentProvider.WebhookRequest("999", requestId, signature))).isFalse();
        assertThat(adapter.verifyWebhook(new PaymentProvider.WebhookRequest(dataId, requestId, "ts=" + timestamp)))
                .isFalse();
        assertThat(adapter.verifyWebhook(new PaymentProvider.WebhookRequest(null, requestId, signature))).isFalse();
    }

    @Test
    void verifyWebhookPreservesAlphanumericDataIdExactlyAsSigned() throws Exception {
        String dataId = "AbC-123xyz";
        String requestId = "req-alphanumeric";
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String signature = "ts=" + timestamp + ",v1=" + hmac(dataId, requestId, timestamp);

        assertThat(adapter.verifyWebhook(new PaymentProvider.WebhookRequest(dataId, requestId, signature))).isTrue();
        assertThat(adapter.verifyWebhook(new PaymentProvider.WebhookRequest(dataId.toLowerCase(), requestId, signature)))
                .isFalse();
    }

    @Test
    void verifyWebhookRejectsSignaturesOutsideTheFiveMinuteTimestampWindow() throws Exception {
        String dataId = "123456";
        String requestId = "req-stale";
        String staleTimestamp = Long.toString(Instant.now().getEpochSecond() - 301);
        String signature = "ts=" + staleTimestamp + ",v1=" + hmac(dataId, requestId, staleTimestamp);

        assertThat(adapter.verifyWebhook(new PaymentProvider.WebhookRequest(dataId, requestId, signature))).isFalse();
    }

    private static PaymentProperties properties(String url) {
        return new PaymentProperties("TEST-TOKEN", WEBHOOK_SECRET, url, null, null, 5);
    }

    private static PaymentProvider.CheckoutRequest checkoutRequest() {
        return new PaymentProvider.CheckoutRequest("order-1", "MX", "MXN", "778.00", "buyer@example.invalid",
                List.of(new PaymentProvider.CheckoutItem("Producto", 2, "349.00")), Instant.now().plusSeconds(1800));
    }

    private static RestClient.Builder builderWithSnakeCase() {
        var mapper = JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
        return RestClient.builder().messageConverters(converters -> {
            converters.clear();
            converters.add(new JacksonJsonHttpMessageConverter(mapper));
        });
    }

    private static String hmac(String dataId, String requestId, String timestamp) throws Exception {
        String manifest = "id:" + dataId + ";request-id:" + requestId + ";ts:" + timestamp + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
    }

    private void route(String path, int status, String body) {
        server.createContext(path, exchange -> {
            record(exchange);
            respond(exchange, status, body);
        });
    }

    private void record(HttpExchange exchange) throws IOException {
        calls.add(new Recorded(exchange.getRequestURI().toString(), exchange.getRequestMethod(),
                exchange.getRequestHeaders().getFirst("Authorization"),
                exchange.getRequestHeaders().getFirst("X-Idempotency-Key"),
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
