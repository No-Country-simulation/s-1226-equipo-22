package app.ecoshop.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class EmailWorkerTest {
    private static final EmailQueueStore.Claim CLAIM = new EmailQueueStore.Claim(
            UUID.randomUUID(), UUID.randomUUID(), "customer@example.test", "Subject", "Body", 1);

    @Test void unconfiguredProviderLeavesQueueUntouched() {
        var store = mock(EmailQueueStore.class);
        var adapter = mock(EmailJSEmailAdapter.class);
        when(adapter.configured()).thenReturn(false);
        new EmailWorker(store, adapter, 86400).run();
        verifyNoInteractions(store);
    }

    @Test void missingCredentialsNeverSimulateSuccess() {
        var adapter = new EmailJSEmailAdapter(new EmailJsProperties("", "", "", ""), new ObjectMapper());
        assertThatThrownBy(() -> adapter.send(new EmailPort.Message("test@example.test", "Test", "Test")))
                .isInstanceOfSatisfying(EmailDeliveryException.class,
                    ex -> assertThat(ex.kind()).isEqualTo(EmailDeliveryException.Kind.CONFIGURATION));
    }

    @Test void rateLimitCarriesRetryAfterAndSuccessfulResponseIsAccepted() throws Exception {
        var server = server(429, "17");
        try {
            var adapter = adapter(server);
            assertThatThrownBy(() -> adapter.send(message()))
                    .isInstanceOfSatisfying(EmailDeliveryException.class, ex -> {
                        assertThat(ex.kind()).isEqualTo(EmailDeliveryException.Kind.TRANSIENT);
                        assertThat(ex.retryAfterSeconds()).isEqualTo(17L);
                    });
        } finally { server.stop(0); }
        server = server(200, null);
        try {
            adapter(server).send(message());
        } finally { server.stop(0); }
    }

    @Test void permanentAndAmbiguousProviderErrorsAreDistinguished() throws Exception {
        var clientServer = server(400, null);
        try {
            assertThatThrownBy(() -> adapter(clientServer).send(message()))
                    .isInstanceOfSatisfying(EmailDeliveryException.class,
                            ex -> assertThat(ex.kind()).isEqualTo(EmailDeliveryException.Kind.PERMANENT));
        } finally { clientServer.stop(0); }
        var ambiguousServer = server(503, null);
        try {
            assertThatThrownBy(() -> adapter(ambiguousServer).send(message()))
                    .isInstanceOfSatisfying(EmailDeliveryException.class,
                            ex -> assertThat(ex.kind()).isEqualTo(EmailDeliveryException.Kind.UNCERTAIN));
        } finally { ambiguousServer.stop(0); }
    }

    @Test void transientRetryUsesPolicyAndCapsProviderRetryAfter() {
        var store = mock(EmailQueueStore.class);
        var adapter = mock(EmailJSEmailAdapter.class);
        var worker = new EmailWorker(store, adapter, 120);
        when(adapter.configured()).thenReturn(true);
        doThrow(new EmailDeliveryException(EmailDeliveryException.Kind.TRANSIENT, 3600L))
                .when(adapter).send(org.mockito.ArgumentMatchers.any());
        worker.process(CLAIM);
        verify(store).retry(CLAIM, Duration.ofSeconds(120));
    }

    @Test void permanentAndUncertainFailuresAreNotRetriedAndSuccessMarksSent() {
        var store = mock(EmailQueueStore.class);
        var adapter = mock(EmailJSEmailAdapter.class);
        var worker = new EmailWorker(store, adapter, 86400);
        doThrow(new EmailDeliveryException(EmailDeliveryException.Kind.PERMANENT, null))
                .when(adapter).send(org.mockito.ArgumentMatchers.any());
        worker.process(CLAIM);
        verify(store).failed(CLAIM, "DELIVERY_FAILED");
        verify(store, never()).retry(CLAIM, Duration.ofSeconds(60));

        doThrow(new EmailDeliveryException(EmailDeliveryException.Kind.UNCERTAIN, null))
                .when(adapter).send(org.mockito.ArgumentMatchers.any());
        worker.process(CLAIM);
        verify(store).failed(CLAIM, "DELIVERY_UNCERTAIN");
        verify(store, never()).sent(CLAIM);

        org.mockito.Mockito.reset(adapter);
        worker.process(CLAIM);
        verify(store).sent(CLAIM);
    }

    @Test void fifthTransientAttemptIsNotRetried() {
        var store = mock(EmailQueueStore.class);
        var adapter = mock(EmailJSEmailAdapter.class);
        doThrow(new EmailDeliveryException(EmailDeliveryException.Kind.TRANSIENT, null))
                .when(adapter).send(org.mockito.ArgumentMatchers.any());
        var finalAttempt = new EmailQueueStore.Claim(CLAIM.id(), CLAIM.lease(), CLAIM.recipient(),
                CLAIM.subject(), CLAIM.body(), 5);
        new EmailWorker(store, adapter, 86400).process(finalAttempt);
        verify(store).failed(finalAttempt, "DELIVERY_FAILED");
        verify(store, never()).retry(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    private static EmailPort.Message message() {
        return new EmailPort.Message("customer@example.test", "Subject", "Body");
    }

    private static EmailJSEmailAdapter adapter(HttpServer server) {
        return new EmailJSEmailAdapter(new EmailJsProperties("service", "template", "public", "private"),
                new ObjectMapper(), HttpClient.newHttpClient(), URI.create("http://localhost:" + server.getAddress().getPort() + "/send"));
    }

    private static HttpServer server(int status, String retryAfter) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/send", exchange -> {
            if (retryAfter != null) exchange.getResponseHeaders().add("Retry-After", retryAfter);
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        return server;
    }
}
