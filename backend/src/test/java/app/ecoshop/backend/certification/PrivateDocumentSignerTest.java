package app.ecoshop.backend.certification;
import static org.assertj.core.api.Assertions.*;
import app.ecoshop.backend.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
class PrivateDocumentSignerTest {
    private final PrivateDocumentSigner signer = new PrivateDocumentSigner("https://ik.example.test/account",
            "test-key", Clock.fixed(Instant.ofEpochSecond(1000), ZoneOffset.UTC));
    @Test void signsForFiveMinutes() {
        assertThat(signer.sign("/certifications/document.pdf"))
                .startsWith("https://ik.example.test/account/certifications/document.pdf?ik-t=1300&ik-s=")
                .matches(".*ik-s=[a-f0-9]{40}");
    }
    @Test void rejectsPathTraversal() {
        assertThatThrownBy(() -> signer.sign("/certifications/../other")).isInstanceOf(ApiException.class);
    }
}
