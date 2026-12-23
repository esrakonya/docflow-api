package io.docflow.api.config;

import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import java.util.Set;

/**
 * Refuses to start with an admin password, JWT secret, database password or MinIO secret
 * that is missing, copied from .env.example, or unusable. Like AiApiKeyValidator: a bad value is reported at startup,
 * naming the variable, instead of becoming an open admin panel or a 500 on the first login.
 */
public final class StartupSecretsValidator {

    static final int MIN_ADMIN_PASSWORD_LENGTH = 12;

    // Values that shipped in .env.example. They are public, so they must never be accepted.
    private static final String EXAMPLE_ADMIN_PASSWORD = "change_this_before_first_run";
    // Database and MinIO passwords that older versions of .env.example and docker-compose.yml shipped.
    private static final Set<String> EXAMPLE_SERVICE_PASSWORDS = Set.of("password", "minioadmin", "minioadminpassword");
    static final int MIN_SERVICE_PASSWORD_LENGTH = 12;

    private StartupSecretsValidator() {}

    public static void validateAdminPassword(String password) {
        if (isUnset(password) || EXAMPLE_ADMIN_PASSWORD.equals(password)
                || password.length() < MIN_ADMIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "ADMIN_PASSWORD must be set in the .env file, at least " + MIN_ADMIN_PASSWORD_LENGTH
                            + " characters long, and not the example value.");
        }
    }

    /**
     * Uses the same decoding and key check as JwtService, so a secret that passes here can
     * really sign tokens (JJWT accepts Base64 without its '=' padding, for example).
     */
    public static void validateJwtSecret(String secret) {
        if (isUnset(secret)) {
            throw invalidJwtSecret();
        }
        try {
            Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        } catch (RuntimeException e) {
            throw invalidJwtSecret();
        }
    }

    /**
     * Passwords of the services the app connects to: the database (SPRING_DATASOURCE_PASSWORD)
     * and MinIO (MINIO_SECRET_KEY). docker-compose.yml gives the same values to Postgres and
     * MinIO, so a weak one here is a weak database or file store.
     */
    public static void validateServicePassword(String variable, String password) {
        if (isUnset(password) || EXAMPLE_SERVICE_PASSWORDS.contains(password)
                || password.length() < MIN_SERVICE_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    variable + " must be set in the .env file, at least " + MIN_SERVICE_PASSWORD_LENGTH
                            + " characters long, and not an example value. Generate one with: openssl rand -hex 24");
        }
    }

    private static IllegalStateException invalidJwtSecret() {
        return new IllegalStateException(
                "JWT_SECRET must be a Base64 value of at least 32 bytes. Generate one with: openssl rand -base64 48");
    }

    private static boolean isUnset(String value) {
        return value == null || value.isBlank() || value.startsWith("${");
    }
}
