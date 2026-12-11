package io.docflow.api.core.admin.service;

import org.checkerframework.checker.units.qual.A;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LoginAttemptService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private record Attempts(int failures, Instant firstFailureAt) { }

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

    public boolean isBlocked(String ip, String username) {
        Attempts entry = attempts.get(key(ip, username));
        if (entry == null) {
            return false;
        } else if (isExpired(entry)) {
            attempts.remove(key(ip, username));
            return false;
        }
        return entry.failures() >= MAX_FAILURES;
    }

    public void recordFailure(String ip, String username) {
        attempts.compute(key(ip, username), (k, entry) -> {
            if (entry == null || isExpired(entry)) {
                return new Attempts(1, Instant.now());
            } else {
                return new Attempts(entry.failures() + 1, entry.firstFailureAt());
            }
        });
    }

    public void recordSuccess(String ip, String username) {
        attempts.remove(key(ip, username));
    }

    private boolean isExpired(Attempts entry) {
        return Instant.now().isAfter(entry.firstFailureAt().plus(LOCK_DURATION));
    }

    private String key(String ip, String username) {
        return ip + "|" + username;
    }
}
