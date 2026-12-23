package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

// A buyer who follows the README must not end up with an app that starts with a publicly
// known admin password, or that starts and then fails with 500 on the first admin login.
// Each check returns the problem as text; StartupSecretsCheck collects them all.
class StartupSecretsValidatorTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${ADMIN_PASSWORD}", "change_this_before_first_run", "elevenchars"})
    void rejectsAdminPasswordsThatAreMissingKnownOrShort(String password) {
        assertThat(StartupSecretsValidator.checkAdminPassword(password))
                .hasValueSatisfying(problem -> assertThat(problem).contains("ADMIN_PASSWORD"));
    }

    @Test
    void acceptsAnAdminPasswordOfTwelveCharacters() {
        assertThat(StartupSecretsValidator.checkAdminPassword("twelve-chars")).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "${JWT_SECRET}",
            "change_this_to_a_long_random_base64_secret_at_least_32_bytes", // not Base64
            "c2hvcnQtc2VjcmV0"                                               // Base64, but 12 bytes
    })
    void rejectsJwtSecretsThatAreMissingNotBase64OrTooShort(String secret) {
        assertThat(StartupSecretsValidator.checkJwtSecret(secret))
                .hasValueSatisfying(problem -> assertThat(problem).contains("JWT_SECRET"));
    }

    // The signing code accepts Base64 without its trailing '=' padding, so the check must too.
    @Test
    void acceptsBase64WithoutPaddingLikeTheSigningCodeDoes() {
        String unpadded = "dGVzdC1zZWNyZXQta2V5LWF0LWxlYXN0LTMyLWJ5dGVzZZ"; // 34 bytes; "==" left off
        assertThat(StartupSecretsValidator.checkJwtSecret(unpadded)).isEmpty();
    }

    // The database and MinIO passwords: the old .env.example and docker-compose.yml shipped
    // "password" and "minioadminpassword", so those are known to everyone who has the package.
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${SPRING_DATASOURCE_PASSWORD}", "password", "minioadmin",
            "minioadminpassword", "elevenchars"})
    void rejectsServicePasswordsThatAreMissingKnownOrShort(String password) {
        assertThat(StartupSecretsValidator.checkServicePassword("SPRING_DATASOURCE_PASSWORD", password))
                .hasValueSatisfying(problem -> assertThat(problem)
                        .contains("SPRING_DATASOURCE_PASSWORD")
                        .contains("openssl rand -hex 24"));
    }

    @Test
    void acceptsAServicePasswordOfTwelveCharacters() {
        assertThat(StartupSecretsValidator.checkServicePassword("MINIO_SECRET_KEY", "twelve-chars")).isEmpty();
    }

    // The template ships in the public repo: whatever it contains must never start the app.
    @Test
    void theEnvExampleCannotStartTheApp() throws IOException {
        Properties example = new Properties();
        example.load(Files.newBufferedReader(Path.of(".env.example")));

        assertThat(StartupSecretsValidator.checkAdminPassword(example.getProperty("ADMIN_PASSWORD"))).isPresent();
        assertThat(StartupSecretsValidator.checkJwtSecret(example.getProperty("JWT_SECRET"))).isPresent();
        assertThat(StartupSecretsValidator.checkServicePassword("SPRING_DATASOURCE_PASSWORD",
                example.getProperty("SPRING_DATASOURCE_PASSWORD"))).isPresent();
        assertThat(StartupSecretsValidator.checkServicePassword("MINIO_SECRET_KEY",
                example.getProperty("MINIO_SECRET_KEY"))).isPresent();
    }
}
