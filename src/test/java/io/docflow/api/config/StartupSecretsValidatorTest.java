package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// A buyer who follows the README must not end up with an app that starts with a publicly
// known admin password, or that starts and then fails with 500 on the first admin login.
class StartupSecretsValidatorTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${ADMIN_PASSWORD}", "change_this_before_first_run", "elevenchars"})
    void rejectsAdminPasswordsThatAreMissingKnownOrShort(String password) {
        assertThatThrownBy(() -> StartupSecretsValidator.validateAdminPassword(password))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_PASSWORD");
    }

    @Test
    void acceptsAnAdminPasswordOfTwelveCharacters() {
        assertThatCode(() -> StartupSecretsValidator.validateAdminPassword("twelve-chars"))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "${JWT_SECRET}",
            "change_this_to_a_long_random_base64_secret_at_least_32_bytes", // not Base64
            "c2hvcnQtc2VjcmV0"                                               // Base64, but 12 bytes
    })
    void rejectsJwtSecretsThatAreMissingNotBase64OrTooShort(String secret) {
        assertThatThrownBy(() -> StartupSecretsValidator.validateJwtSecret(secret))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    // The signing code accepts Base64 without its trailing '=' padding, so the check must too.
    @Test
    void acceptsBase64WithoutPaddingLikeTheSigningCodeDoes() {
        String unpadded = "dGVzdC1zZWNyZXQta2V5LWF0LWxlYXN0LTMyLWJ5dGVzZZ"; // 34 bytes; "==" left off
        assertThatCode(() -> StartupSecretsValidator.validateJwtSecret(unpadded))
                .doesNotThrowAnyException();
    }

    // The database and MinIO passwords: the old .env.example and docker-compose.yml shipped
    // "password" and "minioadminpassword", so those are known to everyone who has the package.
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${SPRING_DATASOURCE_PASSWORD}", "password", "minioadmin",
            "minioadminpassword", "elevenchars"})
    void rejectsServicePasswordsThatAreMissingKnownOrShort(String password) {
        assertThatThrownBy(() -> StartupSecretsValidator.validateServicePassword("SPRING_DATASOURCE_PASSWORD", password))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SPRING_DATASOURCE_PASSWORD")
                .hasMessageContaining("openssl rand -hex 24");
    }

    @Test
    void acceptsAServicePasswordOfTwelveCharacters() {
        assertThatCode(() -> StartupSecretsValidator.validateServicePassword("MINIO_SECRET_KEY", "twelve-chars"))
                .doesNotThrowAnyException();
    }

    // The template ships in the public repo: whatever it contains must never start the app.
    @Test
    void theEnvExampleCannotStartTheApp() throws IOException {
        Properties example = new Properties();
        example.load(Files.newBufferedReader(Path.of(".env.example")));

        assertThatThrownBy(() -> StartupSecretsValidator.validateAdminPassword(example.getProperty("ADMIN_PASSWORD")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> StartupSecretsValidator.validateJwtSecret(example.getProperty("JWT_SECRET")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> StartupSecretsValidator.validateServicePassword("SPRING_DATASOURCE_PASSWORD",
                example.getProperty("SPRING_DATASOURCE_PASSWORD")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> StartupSecretsValidator.validateServicePassword("MINIO_SECRET_KEY",
                example.getProperty("MINIO_SECRET_KEY")))
                .isInstanceOf(IllegalStateException.class);
    }
}
