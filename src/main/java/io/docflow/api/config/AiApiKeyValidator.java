package io.docflow.api.config;

import java.util.Set;

public final class AiApiKeyValidator {

    private static final Set<String> PLACEHOLDER_VALUES = Set.of("your_key_here");

    private AiApiKeyValidator() {}

    public static void validate(String provider, String anthropicKey, String geminiKey) {
        switch (provider.toLowerCase()) {
            case "anthropic", "claude" -> requireKey(anthropicKey, "ANTHROPIC_API_KEY", provider);
            case "gemini", "google" -> requireKey(geminiKey, "GEMINI_API_KEY", provider);
            default -> {  }
        }
    }

    private static void requireKey(String key, String envName, String provider) {
        if (isMissing(key)) {
            throw new IllegalStateException(
                    "AI_PROVIDER is '" + provider + "' but " + envName + " is not set. "
                            + "Add your API key to the .env file.");
        }
    }

    private static boolean isMissing(String key) {
        if (key == null || key.isBlank() || key.startsWith("${") || PLACEHOLDER_VALUES.contains(key)) {
            return true;
        }
        return false;
    }
}
