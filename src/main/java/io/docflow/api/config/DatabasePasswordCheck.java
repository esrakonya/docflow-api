package io.docflow.api.config;

import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.stereotype.Component;

/**
 * Stops startup when the database password is missing, short or a publicly known example.
 * Reads JdbcConnectionDetails, the password Spring really connects with.
 */
@Component
public class DatabasePasswordCheck {

    public DatabasePasswordCheck(JdbcConnectionDetails database) {
        StartupSecretsValidator.validateServicePassword("SPRING_DATASOURCE_PASSWORD", database.getPassword());
    }
}
