package io.docflow.api.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

@Validated
@Configuration
@ConfigurationProperties(prefix = "app")
@Getter @Setter
public class AppProperties {

    private final Security security = new Security();

    @Valid
    private final Storage storage = new Storage();

    private final Admin admin = new Admin();

    @Getter @Setter
    public static class Security {
        private String jwtSecret;
        private long jwtExpirationMs;
    }

    @Getter @Setter
    public static class Admin {
        private String username = "admin";
        private String password = "admin123";
    }

    @Getter @Setter
    public static class Storage {
        private String type = "minio";
        @Min(0)
        private int retentionDays = 30;
    }

    public static final String DOCUMENT_UPLOADED_TOPIC = "document-uploaded";
}
