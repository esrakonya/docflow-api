package io.docflow.api.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Checks every secret and key the app needs while it starts, and stops it with one report
 * that lists all problems. Before this, each check stopped the app on its own, so a buyer
 * with an unfilled .env had to restart once per wrong setting.
 *
 * Values are read from the Environment, not injected with @Value, so a setting that is not
 * set at all is reported like the others instead of failing on an unresolvable placeholder.
 * The database password comes from JdbcConnectionDetails: the password Spring really
 * connects with, whether from SPRING_DATASOURCE_PASSWORD or from Testcontainers.
 *
 * StartupSecretsCheckOrder makes the database connection wait for this check.
 */
@Component(StartupSecretsCheck.BEAN_NAME)
public class StartupSecretsCheck {

    public static final String BEAN_NAME = "startupSecretsCheck";

    public StartupSecretsCheck(Environment environment, ObjectProvider<JdbcConnectionDetails> database) {
        List<String> problems = new ArrayList<>();

        StartupSecretsValidator.checkAdminPassword(read(environment, "app.admin.password"))
                .ifPresent(problems::add);
        StartupSecretsValidator.checkJwtSecret(read(environment, "docflow.security.jwt.secret"))
                .ifPresent(problems::add);
        AiApiKeyValidator.check(
                        read(environment, "docflow.ai.provider"),
                        read(environment, "spring.ai.anthropic.api-key"),
                        read(environment, "spring.ai.google.genai.api-key"))
                .ifPresent(problems::add);
        Optional.ofNullable(database.getIfAvailable())
                .flatMap(db -> StartupSecretsValidator.checkServicePassword("SPRING_DATASOURCE_PASSWORD", db.getPassword()))
                .ifPresent(problems::add);
        if ("minio".equals(read(environment, "storage.type"))) {
            StartupSecretsValidator.checkServicePassword("MINIO_SECRET_KEY", read(environment, "storage.minio.secret-key"))
                    .ifPresent(problems::add);
        }

        if (!problems.isEmpty()) {
            throw new StartupSecretsException(problems);
        }
    }

    // A property whose ${VARIABLE} is not set cannot be resolved; that is the same as unset.
    private static String read(Environment environment, String key) {
        try {
            return environment.getProperty(key);
        } catch (IllegalArgumentException unresolvable) {
            return null;
        }
    }
}
