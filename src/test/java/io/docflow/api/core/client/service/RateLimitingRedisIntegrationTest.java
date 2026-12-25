package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.infrastructure.exception.RateLimitExceededException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// RateLimitingServiceTest mocks Redis. This test runs the real Lua script against a REAL Redis.
// Spring is not started: just Redis + RateLimitingService, so it runs fast.
// The clock is the test's own, so it can step across minute boundaries without waiting.
@Testcontainers
class RateLimitingRedisIntegrationTest {

    // A real Redis starts in Docker before the tests and stops afterwards.
    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redisTemplate;

    // The start of a minute.
    private static final Instant MINUTE_START = Instant.parse("2026-12-25T10:00:00Z");

    private final TestClock clock = new TestClock();
    private final RateLimitingService service = new RateLimitingService(redisTemplate, clock);

    // Spring normally creates this connection; without Spring we build it by hand.
    @BeforeAll
    static void connect() {
        connectionFactory = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        connectionFactory.destroy();
    }

    @Test
    @DisplayName("The first upload reports one used, and the full limit back when neither minute counts it any more")
    void firstRequest() {
        clock.at(MINUTE_START.plusSeconds(10));

        RateLimitStatus status = service.checkRateLimit(newClient());

        assertThat(status).isEqualTo(new RateLimitStatus(5, 4, 110, 0));
    }

    @Test
    @DisplayName("No burst at the minute boundary: a full minute still counts a second later")
    void noBurstAtTheBoundary() {
        ApiClientDto client = newClient();
        clock.at(MINUTE_START.plusSeconds(59));
        uploadsAllowed(client, 5);
        assertThat(rejected(client)).isTrue();

        // A fixed window would allow 5 more here; the previous minute still counts at 59/60.
        clock.at(MINUTE_START.plusSeconds(61));

        assertThat(rejected(client)).isTrue();
    }

    @Test
    @DisplayName("The previous minute slides out gradually: halfway through the next minute, half of it still counts")
    void previousMinuteSlidesOut() {
        ApiClientDto client = newClient();
        clock.at(MINUTE_START.plusSeconds(59));
        uploadsAllowed(client, 5);

        // 5 x 0.5 = 2.5 used, so exactly 2 more fit under 5.
        clock.at(MINUTE_START.plusSeconds(90));

        uploadsAllowed(client, 2);
        assertThat(rejected(client)).isTrue();
    }

    @Test
    @DisplayName("Rejected requests are not counted, so a client that keeps trying is not locked out for longer")
    void rejectedRequestsAreNotCounted() {
        ApiClientDto client = newClient();
        clock.at(MINUTE_START.plusSeconds(59));
        uploadsAllowed(client, 5);
        for (int i = 0; i < 10; i++) {
            assertThat(rejected(client)).isTrue();
        }

        // Same as without the 10 rejected ones: 2 more fit.
        clock.at(MINUTE_START.plusSeconds(90));

        uploadsAllowed(client, 2);
        assertThat(rejected(client)).isTrue();
    }

    @Test
    @DisplayName("Retry-After is never too early: one second before it the request is still refused, at it the request goes through")
    void retryAfterIsExact() {
        ApiClientDto client = newClient();
        Instant full = MINUTE_START.plusMillis(50_500);
        clock.at(full);
        uploadsAllowed(client, 5);

        long retryAfter = rejectionStatus(client).retryAfterSeconds();
        assertThat(retryAfter).isEqualTo(22);

        clock.at(full.plusSeconds(retryAfter - 1));
        assertThat(rejected(client)).isTrue();

        clock.at(full.plusSeconds(retryAfter));
        assertThat(rejected(client)).isFalse();
    }

    @Test
    @DisplayName("A minute's counter expires on its own once it no longer counts")
    void countersExpire() {
        ApiClientDto client = newClient();
        clock.at(MINUTE_START.plusSeconds(10));

        service.checkRateLimit(client);

        String key = "ratelimit:" + client.getId() + ":" + MINUTE_START.getEpochSecond() / 60;
        assertThat(redisTemplate.getExpire(key)).isBetween(1L, 120L);
    }

    // Polling for results must not use up the upload limit, and the other way round.
    @Test
    @DisplayName("Uploads and other API calls are counted separately")
    void uploadsAndOtherApiCallsAreCountedSeparately() {
        ApiClientDto client = newClient();
        clock.at(MINUTE_START.plusSeconds(10));

        for (int i = 0; i < 10; i++) {
            service.checkApiRateLimit(client);
        }
        RateLimitStatus upload = service.checkRateLimit(client);
        RateLimitStatus api = service.checkApiRateLimit(client).orElseThrow();

        assertThat(upload.remaining()).isEqualTo(4);
        assertThat(api.remaining()).isEqualTo(49);
    }

    private ApiClientDto newClient() {
        return ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Window Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .rateLimitPerMin(5)
                .apiRateLimitPerMin(60)
                .build();
    }

    private void uploadsAllowed(ApiClientDto client, int count) {
        for (int i = 0; i < count; i++) {
            assertThat(rejected(client)).as("upload %d of %d", i + 1, count).isFalse();
        }
    }

    private boolean rejected(ApiClientDto client) {
        return rejectionStatus(client) != null;
    }

    private RateLimitStatus rejectionStatus(ApiClientDto client) {
        try {
            service.checkRateLimit(client);
            return null;
        } catch (RateLimitExceededException e) {
            return e.getStatus();
        }
    }

    /** A clock the test sets by hand. */
    private static final class TestClock extends Clock {
        private Instant now = MINUTE_START;

        void at(Instant instant) {
            now = instant;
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

        @Override
        public long millis() {
            return now.toEpochMilli();
        }
    }
}
