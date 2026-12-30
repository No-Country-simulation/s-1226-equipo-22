package app.ecoshop.backend.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Límite de verificaciones de pago: una cada 10 segundos por usuario (ARCHITECTURE §3.2). */
class OrderSyncRateLimiterTest {

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void allowsOneVerificationPerWindowAndSeparatesUsers() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        OrderSyncRateLimiter limiter = new OrderSyncRateLimiter(clock);
        UUID user = UUID.randomUUID();
        UUID other = UUID.randomUUID();

        limiter.check(user);
        assertThatCode(() -> limiter.check(other)).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.check(user))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.RATE_LIMITED));

        clock.advance(Duration.ofSeconds(10));
        assertThatCode(() -> limiter.check(user)).doesNotThrowAnyException();
    }
}
