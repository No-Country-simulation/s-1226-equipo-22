package app.ecoshop.backend.support;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
class EmailWorkerTest {
    @Test void unconfiguredProviderLeavesQueueUntouched() {
        var store = mock(EmailQueueStore.class);
        var adapter = mock(EmailJSEmailAdapter.class);
        when(adapter.configured()).thenReturn(false);
        new EmailWorker(store, adapter, 86400).run();
        verifyNoInteractions(store);
    }
    @Test void missingCredentialsNeverSimulateSuccess() {
        var adapter = new EmailJSEmailAdapter(new EmailJsProperties("", "", "", ""),
                new tools.jackson.databind.ObjectMapper());
        assertThatThrownBy(() -> adapter.send(new EmailPort.Message("test@example.test", "Test", "Test")))
                .isInstanceOfSatisfying(EmailDeliveryException.class,
                    ex -> assertThat(ex.kind()).isEqualTo(EmailDeliveryException.Kind.CONFIGURATION));
    }
}
