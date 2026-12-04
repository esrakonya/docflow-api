package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Fail fast at startup when the key for the selected AI provider is missing,
// instead of failing on the first upload after three Kafka retries.
class AiApiKeyValidatorTest {

    @Test
    void anthropicWithRealLookingKey_passes() {
        assertThatCode(() -> AiApiKeyValidator.validate("anthropic", "sk-ant-api03-abc", null))
                .doesNotThrowAnyException();
    }

    // A parameterized test runs once per value. @NullAndEmptySource adds null and "".
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${ANTHROPIC_API_KEY}", "your_key_here"})
    void anthropicWithMissingKey_failsWithClearMessage(String anthropicKey) {
        assertThatThrownBy(() -> AiApiKeyValidator.validate("anthropic", anthropicKey, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    @Test
    void geminiWithRealLookingKey_passes() {
        assertThatCode(() -> AiApiKeyValidator.validate("gemini", null, "AIza-test-key"))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${GEMINI_API_KEY}", "your_key_here"})
    void geminiWithMissingKey_failsWithClearMessage(String geminiKey) {
        assertThatThrownBy(() -> AiApiKeyValidator.validate("gemini", null, geminiKey))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GEMINI_API_KEY");
    }

}
