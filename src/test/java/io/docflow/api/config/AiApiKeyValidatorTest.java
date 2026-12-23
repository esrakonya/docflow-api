package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// Fail fast at startup when the key for the selected AI provider is missing,
// instead of failing on the first upload after three Kafka retries.
class AiApiKeyValidatorTest {

    @Test
    void anthropicWithRealLookingKey_passes() {
        assertThat(AiApiKeyValidator.check("anthropic", "sk-ant-api03-abc", null)).isEmpty();
    }

    // A parameterized test runs once per value. @NullAndEmptySource adds null and "".
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${ANTHROPIC_API_KEY}", "your_key_here"})
    void anthropicWithMissingKey_failsWithClearMessage(String anthropicKey) {
        assertThat(AiApiKeyValidator.check("anthropic", anthropicKey, null))
                .hasValueSatisfying(problem -> assertThat(problem).contains("ANTHROPIC_API_KEY"));
    }

    @Test
    void geminiWithRealLookingKey_passes() {
        assertThat(AiApiKeyValidator.check("gemini", null, "AIza-test-key")).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${GEMINI_API_KEY}", "your_key_here"})
    void geminiWithMissingKey_failsWithClearMessage(String geminiKey) {
        assertThat(AiApiKeyValidator.check("gemini", null, geminiKey))
                .hasValueSatisfying(problem -> assertThat(problem).contains("GEMINI_API_KEY"));
    }

    // An unknown provider used to fail later, when the chat client was built.
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"openai", "${AI_PROVIDER}"})
    void unknownOrMissingProvider_isReportedAsAProblem(String provider) {
        assertThat(AiApiKeyValidator.check(provider, "sk-ant-api03-abc", "AIza-test-key"))
                .hasValueSatisfying(problem -> assertThat(problem).contains("AI_PROVIDER"));
    }
}
