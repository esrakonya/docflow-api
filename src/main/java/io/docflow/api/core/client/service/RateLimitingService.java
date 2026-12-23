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

import java.util.List;
import java.util.Optional;

/**
 * Two per-minute limits per client, each with its own Redis counter:
 * uploads (the plan's rateLimitPerMin) and every other API call (apiRateLimitPerMin).
 * Clients poll for results, so the second limit is higher, and polling never uses up uploads.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RateLimitingService {

    private final StringRedisTemplate redisTemplate;

    private static final String WINDOW_SECONDS = "60";

    // Returns {count, secondsUntilReset}. Redis runs the script as one step,
    // so no other request can slip in between INCR and EXPIRE.
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> RATE_LIMIT_SCRIPT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            local ttl = redis.call('TTL', KEYS[1])
            if ttl == -1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
                ttl = tonumber(ARGV[1])
            end
            return {count, ttl}
            """, List.class);

    /**
     * Uploads. When Redis cannot be reached the upload is refused (503): an upload costs an
     * AI call, so it is not accepted without a working limit.
     */
    public RateLimitStatus checkRateLimit(ApiClientDto clientDto) {
        List<?> result;
        try {
            result = count("ratelimit:" + clientDto.getId());
        } catch (DataAccessException e) {
            log.error("Redis unavailable while checking rate limit for client: {}", clientDto.getId(), e);
            throw new RateLimitUnavailableException("Rate limiting is temporarily unavailable. Please retry shortly.", e);
        }
        return evaluate(result, clientDto, clientDto.getRateLimitPerMin(), "requests");
    }

    /**
     * Every other API call. When Redis cannot be reached the call goes through without a
     * limit (empty result, no headers): these calls are cheap, and clients keep reading
     * their results while Redis is down.
     */
    public Optional<RateLimitStatus> checkApiRateLimit(ApiClientDto clientDto) {
        List<?> result;
        try {
            result = count("ratelimit:api:" + clientDto.getId());
        } catch (DataAccessException e) {
            log.warn("Redis unavailable; API call by client {} goes through without a rate limit", clientDto.getId(), e);
            return Optional.empty();
        }
        return Optional.of(evaluate(result, clientDto, clientDto.getApiRateLimitPerMin(), "API requests"));
    }

    private List<?> count(String key) {
        return redisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(key), WINDOW_SECONDS);
    }

    private RateLimitStatus evaluate(List<?> result, ApiClientDto clientDto, int limit, String what) {
        long count = ((Number) result.get(0)).longValue();
        // TTL is in whole seconds, so in the last half second it reads 0; never tell a client to retry in 0 seconds.
        long resetSeconds = Math.max(1, ((Number) result.get(1)).longValue());
        int remaining = (int) Math.max(0, limit - count);
        RateLimitStatus status = new RateLimitStatus(limit, remaining, resetSeconds);

        if (count > limit) {
            log.warn("Rate limit exceeded for client: {} (Plan: {}, Limit: {} {})", clientDto.getId(), clientDto.getPlanName(), limit, what);
            throw new RateLimitExceededException(
                    String.format("Rate limit exceeded for %s tier (%d %s per minute)", clientDto.getPlanName(), limit, what),
                    status
            );
        }
        return status;
    }
}
