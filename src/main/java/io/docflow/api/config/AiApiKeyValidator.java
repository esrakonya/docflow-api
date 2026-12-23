package io.docflow.api.config;

import java.util.Optional;
import java.util.Set;

/**
 * Checks that AI_PROVIDER names a supported provider and that its key is set. A missing key
 * would otherwise only show on the first upload, after three Kafka retries.
 */
public final class AiApiKeyValidator {

    private static final Set<String> PLACEHOLDER_VALUES = Set.of("your_key_here");

    private AiApiKeyValidator() {}

    public static Optional<String> check(String provider, String anthropicKey, String geminiKey) {
        String name = StartupSecretsValidator.isUnset(provider) ? "" : provider.toLowerCase();
        return switch (name) {
            case "anthropic", "claude" -> requireKey(anthropicKey, "ANTHROPIC_API_KEY", provider);
            case "gemini", "google" -> requireKey(geminiKey, "GEMINI_API_KEY", provider);
            default -> Optional.of("AI_PROVIDER must be 'anthropic' or 'google'"
                    + (name.isEmpty() ? "; it is not set." : ", not '" + provider + "'."));
        };
    }

    private static Optional<String> requireKey(String key, String envName, String provider) {
        if (StartupSecretsValidator.isUnset(key) || PLACEHOLDER_VALUES.contains(key)) {
            return Optional.of("AI_PROVIDER is '" + provider + "' but " + envName
                    + " is not set. Add your API key.");
        }
        return Optional.empty();
    }
}
