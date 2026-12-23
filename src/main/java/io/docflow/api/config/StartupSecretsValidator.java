package io.docflow.api.config;

import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import java.util.Optional;
import java.util.Set;

/**
 * Checks for the admin password, JWT secret, database password and MinIO secret. Each check
 * returns what is wrong, naming the variable, or nothing. StartupSecretsCheck runs them all
 * at startup and reports every problem at once, so a value copied from .env.example or an
 * unusable one never becomes an open admin panel or a 500 on the first login.
 */
public final class StartupSecretsValidator {

    static final int MIN_ADMIN_PASSWORD_LENGTH = 12;
    static final int MIN_SERVICE_PASSWORD_LENGTH = 12;

    // Values that shipped in .env.example or docker-compose.yml. They are public, so they
    // must never be accepted.
    private static final String EXAMPLE_ADMIN_PASSWORD = "change_this_before_first_run";
    private static final Set<String> EXAMPLE_SERVICE_PASSWORDS = Set.of("password", "minioadmin", "minioadminpassword");

    private StartupSecretsValidator() {}

    public static Optional<String> checkAdminPassword(String password) {
        if (isUnset(password) || EXAMPLE_ADMIN_PASSWORD.equals(password)
                || password.length() < MIN_ADMIN_PASSWORD_LENGTH) {
            return Optional.of("ADMIN_PASSWORD must be set, at least " + MIN_ADMIN_PASSWORD_LENGTH
                    + " characters long, and not the example value.");
        }
        return Optional.empty();
    }

    /**
     * Uses the same decoding and key check as JwtService, so a secret that passes here can
     * really sign tokens (JJWT accepts Base64 without its '=' padding, for example).
     */
    public static Optional<String> checkJwtSecret(String secret) {
        Optional<String> problem = Optional.of(
                "JWT_SECRET must be a Base64 value of at least 32 bytes. Generate one with: openssl rand -base64 48");
        if (isUnset(secret)) {
            return problem;
        }
        try {
            Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
            return Optional.empty();
        } catch (RuntimeException e) {
            return problem;
        }
    }

    /**
     * Passwords of the services the app connects to: the database (SPRING_DATASOURCE_PASSWORD)
     * and MinIO (MINIO_SECRET_KEY). docker-compose.yml gives the same values to Postgres and
     * MinIO, so a weak one here is a weak database or file store.
     */
    public static Optional<String> checkServicePassword(String variable, String password) {
        if (isUnset(password) || EXAMPLE_SERVICE_PASSWORDS.contains(password)
                || password.length() < MIN_SERVICE_PASSWORD_LENGTH) {
            return Optional.of(variable + " must be set, at least " + MIN_SERVICE_PASSWORD_LENGTH
                    + " characters long, and not an example value. Generate one with: openssl rand -hex 24");
        }
        return Optional.empty();
    }

    static boolean isUnset(String value) {
        return value == null || value.isBlank() || value.startsWith("${");
    }
}
