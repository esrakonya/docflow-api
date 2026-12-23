package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The database connection (and Flyway on top of it) must wait for the startup check. When
 * the database rejects the password, the connection would fail first, and the buyer would
 * see "password authentication failed" instead of the list of wrong settings.
 */
class StartupSecretsCheckOrderTest {

    @Test
    void theDataSourceIsCreatedOnlyAfterTheCheckPassed() {
        List<String> created = new ArrayList<>();
        new ApplicationContextRunner()
                .withUserConfiguration(StartupSecretsCheckOrder.class)
                // Registered first, so without the ordering Spring would create it first.
                .withBean("dataSource", DataSource.class, () -> {
                    created.add("dataSource");
                    return new SimpleDriverDataSource();
                })
                .withBean(StartupSecretsCheck.BEAN_NAME, StartupSecretsCheck.class, () -> {
                    created.add("startupSecretsCheck");
                    return null;
                })
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    context.getBean(DataSource.class);
                    assertThat(created).containsExactly("startupSecretsCheck", "dataSource");
                });
    }
}
