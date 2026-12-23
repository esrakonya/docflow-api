package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The app must not start against a database whose password is publicly known. The check
 * reads JdbcConnectionDetails, the password Spring really connects with, whether it comes
 * from SPRING_DATASOURCE_PASSWORD or from Testcontainers.
 */
class DatabasePasswordCheckTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(DatabasePasswordCheck.class);

    @Test
    void refusesToStartWithTheOldExamplePassword() {
        contextRunner
                .withBean(JdbcConnectionDetails.class, () -> connectionWithPassword("password"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .hasMessageContaining("SPRING_DATASOURCE_PASSWORD");
                });
    }

    @Test
    void startsWithAStrongPassword() {
        contextRunner
                .withBean(JdbcConnectionDetails.class, () -> connectionWithPassword("9f2c4e7a1b3d5f60"))
                .run(context -> assertThat(context).hasNotFailed());
    }

    private static JdbcConnectionDetails connectionWithPassword(String password) {
        return new JdbcConnectionDetails() {
            @Override public String getUsername() { return "user"; }
            @Override public String getPassword() { return password; }
            @Override public String getJdbcUrl() { return "jdbc:postgresql://localhost:5432/docflow_db"; }
        };
    }
}
