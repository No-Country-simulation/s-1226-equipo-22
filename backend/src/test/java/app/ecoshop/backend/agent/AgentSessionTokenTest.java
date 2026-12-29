package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Sesión firmada del chat con HMAC-SHA256 (ARCHITECTURE §4.2). */
class AgentSessionTokenTest {

    private AgentProperties properties;
    private AgentSessionToken tokens;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        properties.setSessionSecret("test-session-secret");
        tokens = new AgentSessionToken(properties);
    }

    @Test
    void issuedTokenRoundTripsTheSessionId() {
        String token = tokens.issue("session-1");
        assertThat(tokens.verify(token)).contains("session-1");
    }

    @Test
    void tamperedPayloadIsRejected() {
        String token = tokens.issue("session-1");
        String[] parts = token.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String forgedPayload = payload.replace("session-1", "session-2");
        String forged = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(forgedPayload.getBytes(StandardCharsets.UTF_8)) + "." + parts[1];

        assertThat(tokens.verify(forged)).isEmpty();
    }

    @Test
    void appendedGarbageIsRejected() {
        assertThat(tokens.verify(tokens.issue("session-1") + "x")).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        properties.setSessionTtlMinutes(-1);
        assertThat(tokens.verify(tokens.issue("session-1"))).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = tokens.issue("session-1");
        properties.setSessionSecret("another-secret");
        assertThat(tokens.verify(token)).isEmpty();
    }

    @Test
    void malformedAndBlankTokensAreRejected() {
        assertThat(tokens.verify(null)).isEmpty();
        assertThat(tokens.verify("")).isEmpty();
        assertThat(tokens.verify("no-dot")).isEmpty();
        assertThat(tokens.verify("a.")).isEmpty();
        assertThat(tokens.verify(".b")).isEmpty();
        assertThat(tokens.verify("!!!.???")).isEmpty();
    }

    @Test
    void blankSecretFailsClosed() {
        properties.setSessionSecret("");
        assertThat(tokens.verify("a.b")).isEmpty();
        assertThatThrownBy(() -> tokens.issue("session-1")).isInstanceOf(IllegalArgumentException.class);
    }
}
