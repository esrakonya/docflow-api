package io.docflow.api.infrastructure.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class ApiKeyGeneratorTest {

    @Test
    void generatedKey_startsWithDocflowPrefix() {
        String apiKey = ApiKeyGenerator.generateRawKey();
        assertThat(apiKey).startsWith("docflow_live_");
    }

    @Test
    void generatedKeys_areUnique() {
        String first = ApiKeyGenerator.generateRawKey();
        String second = ApiKeyGenerator.generateRawKey();
        assertThat(first).isNotEqualTo(second);
    }
}
