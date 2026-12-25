package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.infrastructure.exception.RateLimitExceededException;
import io.docflow.api.infrastructure.exception.RateLimitUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Two per-minute limits per client, each with its own Redis counters:
 * uploads (the plan's rateLimitPerMin) and every other API call (apiRateLimitPerMin).
 * Clients poll for results, so the second limit is higher, and polling never uses up uploads.
 *
 * <p>Both are sliding windows over the last 60 seconds (see {@link SlidingWindow}): one counter
 * per clock minute, and the previous minute still counts for the part of it inside the window.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RateLimitingService {

    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    // A minute's counter is read during that minute and the next one, then it is no longer needed.
    private static final String COUNTER_TTL_SECONDS = String.valueOf(2 * SlidingWindow.WINDOW_SECONDS);

    // KEYS: this minute's counter, the previous minute's. ARGV: limit, previous minute's weight, TTL.
    // Returns {allowed (1 or 0), this minute's count, previous minute's count}. Redis runs the
    // script as one step, so no other request can slip in between reading and counting.
    // A rejected request is not counted: a client that keeps trying while over the limit
    // would otherwise stay locked out into the next minutes.
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> RATE_LIMIT_SCRIPT = RedisScript.of("""
            local current = tonumber(redis.call('GET', KEYS[1]) or '0')
            local previous = tonumber(redis.call('GET', KEYS[2]) or '0')
            if previous * tonumber(ARGV[2]) + current + 1 > tonumber(ARGV[1]) then
                return {0, current, previous}
            end
            current = redis.call('INCR', KEYS[1])
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            return {1, current, previous}
            """, List.class);

    /**
     * Uploads. When Redis cannot be reached the upload is refused (503): an upload costs an
     * AI call, so it is not accepted without a working limit.
     */
    public RateLimitStatus checkRateLimit(ApiClientDto clientDto) {
        try {
            return check("ratelimit:" + clientDto.getId(), clientDto, clientDto.getRateLimitPerMin(), "requests");
        } catch (DataAccessException e) {
            log.error("Redis unavailable while checking rate limit for client: {}", clientDto.getId(), e);
            throw new RateLimitUnavailableException("Rate limiting is temporarily unavailable. Please retry shortly.", e);
        }
    }

    /**
     * Every other API call. When Redis cannot be reached the call goes through without a
     * limit (empty result, no headers): these calls are cheap, and clients keep reading
     * their results while Redis is down.
     */
    public Optional<RateLimitStatus> checkApiRateLimit(ApiClientDto clientDto) {
        try {
            return Optional.of(check("ratelimit:api:" + clientDto.getId(), clientDto, clientDto.getApiRateLimitPerMin(), "API requests"));
        } catch (DataAccessException e) {
            log.warn("Redis unavailable; API call by client {} goes through without a rate limit", clientDto.getId(), e);
            return Optional.empty();
        }
    }

    private RateLimitStatus check(String keyPrefix, ApiClientDto clientDto, int limit, String what) {
        long nowMillis = clock.millis();
        long windowMillis = SlidingWindow.WINDOW_SECONDS * 1000L;
        long minute = Math.floorDiv(nowMillis, windowMillis);
        double elapsedSeconds = Math.floorMod(nowMillis, windowMillis) / 1000.0;

        List<?> result = redisTemplate.execute(RATE_LIMIT_SCRIPT,
                List.of(keyPrefix + ":" + minute, keyPrefix + ":" + (minute - 1)),
                String.valueOf(limit),
                BigDecimal.valueOf(SlidingWindow.previousWeight(elapsedSeconds)).toPlainString(),
                COUNTER_TTL_SECONDS);

        boolean allowed = ((Number) result.get(0)).longValue() == 1;
        long current = ((Number) result.get(1)).longValue();
        long previous = ((Number) result.get(2)).longValue();
        RateLimitStatus status = SlidingWindow.status(limit, current, previous, elapsedSeconds);

        if (!allowed) {
            log.warn("Rate limit exceeded for client: {} (Plan: {}, Limit: {} {})", clientDto.getId(), clientDto.getPlanName(), limit, what);
            throw new RateLimitExceededException(
                    String.format("Rate limit exceeded for %s tier (%d %s per minute)", clientDto.getPlanName(), limit, what),
                    status
            );
        }
        return status;
    }
}
