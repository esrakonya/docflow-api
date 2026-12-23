package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A buyer who starts the app with an unfilled .env must see every wrong setting in one
 * report, not one per restart.
 */
class StartupSecretsCheckTest {

    // A variable that is set nowhere, so the placeholder stays unresolved on every machine.
    // (CI sets JWT_SECRET and ADMIN_PASSWORD, so "${JWT_SECRET}" would resolve there.)
    private static final String UNSET = "DOCFLOW_TEST_VARIABLE_THAT_IS_NEVER_SET";

    private static final String[] GOOD = {
            "app.admin.password=a-good-admin-password",
            "docflow.security.jwt.secret=dGVzdC1zZWNyZXQta2V5LWF0LWxlYXN0LTMyLWJ5dGVzZZ",
            "docflow.ai.provider=anthropic",
            "spring.ai.anthropic.api-key=sk-ant-api03-abc",
            "storage.type=minio",
            "storage.minio.secret-key=a-good-minio-secret",
    };

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(StartupSecretsCheck.class);

    @Test
    void reportsEveryProblemAtOnce() {
        contextRunner
                .withPropertyValues(
                        "app.admin.password=short",
                        "docflow.security.jwt.secret=${" + UNSET + "}",
                        "docflow.ai.provider=anthropic",
                        "spring.ai.anthropic.api-key=your_key_here",
                        "storage.type=minio",
                        "storage.minio.secret-key=minioadminpassword")
                .withBean(JdbcConnectionDetails.class, () -> connectionWithPassword("password"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable failure = rootCause(context.getStartupFailure());
                    assertThat(failure).isInstanceOf(StartupSecretsException.class);
                    assertThat(((StartupSecretsException) failure).problems())
                            .hasSize(5)
                            .anySatisfy(p -> assertThat(p).contains("ADMIN_PASSWORD"))
                            .anySatisfy(p -> assertThat(p).contains("JWT_SECRET"))
                            .anySatisfy(p -> assertThat(p).contains("ANTHROPIC_API_KEY"))
                            .anySatisfy(p -> assertThat(p).contains("SPRING_DATASOURCE_PASSWORD"))
                            .anySatisfy(p -> assertThat(p).contains("MINIO_SECRET_KEY"));
                });
    }

    // With nothing set at all (no .env), the check must still report, not crash on a placeholder.
    @Test
    void reportsSettingsThatAreNotSetAtAll() {
        contextRunner
                .withPropertyValues("app.admin.password=${" + UNSET + "}")
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable failure = rootCause(context.getStartupFailure());
                    assertThat(failure).isInstanceOf(StartupSecretsException.class);
                    assertThat(((StartupSecretsException) failure).problems())
                            .anySatisfy(p -> assertThat(p).contains("ADMIN_PASSWORD"))
                            .anySatisfy(p -> assertThat(p).contains("JWT_SECRET"))
                            .anySatisfy(p -> assertThat(p).contains("AI_PROVIDER"));
                });
    }

    @Test
    void startsWhenEverythingIsSet() {
        contextRunner
                .withPropertyValues(GOOD)
                .withBean(JdbcConnectionDetails.class, () -> connectionWithPassword("9f2c4e7a1b3d5f60"))
                .run(context -> assertThat(context).hasNotFailed());
    }

    // With local storage there is no MinIO, so its secret is not needed.
    @Test
    void doesNotAskForTheMinioSecretWithLocalStorage() {
        contextRunner
                .withPropertyValues(GOOD)
                .withPropertyValues("storage.type=local", "storage.minio.secret-key=")
                .withBean(JdbcConnectionDetails.class, () -> connectionWithPassword("9f2c4e7a1b3d5f60"))
                .run(context -> assertThat(context).hasNotFailed());
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && !(cause instanceof StartupSecretsException)) {
            cause = cause.getCause();
        }
        return cause;
    }

    private static JdbcConnectionDetails connectionWithPassword(String password) {
        return new JdbcConnectionDetails() {
            @Override public String getUsername() { return "user"; }
            @Override public String getPassword() { return password; }
            @Override public String getJdbcUrl() { return "jdbc:postgresql://localhost:5432/docflow_db"; }
        };
    }
}
