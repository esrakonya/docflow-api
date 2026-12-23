package io.docflow.api.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A buyer runs docker-compose.yml on a server. Docker opens published ports past the host
 * firewall (ufw), so a service published on 0.0.0.0 is on the internet. Only the app may be;
 * the database, Kafka, Redis, MinIO and Zipkin stay on 127.0.0.1. Their passwords come from
 * .env, never from this file, which every buyer has.
 */
class DockerComposeSecurityTest {

    private static Map<String, Map<String, Object>> services;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void readCompose() throws IOException {
        try (Reader reader = Files.newBufferedReader(Path.of("docker-compose.yml"))) {
            Map<String, Object> compose = new Yaml().load(reader);
            services = (Map<String, Map<String, Object>>) compose.get("services");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void onlyTheAppIsPublishedBeyondThisMachine() {
        List<String> open = new ArrayList<>();
        services.forEach((name, service) -> {
            if (name.equals("app")) {
                return;
            }
            for (Object port : (List<Object>) service.getOrDefault("ports", List.of())) {
                if (!port.toString().startsWith("127.0.0.1:")) {
                    open.add(name + " " + port);
                }
            }
        });
        assertThat(services).containsKeys("postgres", "minio", "redis", "kafka");
        assertThat(open).as("ports published on every network interface").isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void noPasswordOrUserIsWrittenInTheComposeFile() {
        List<String> literal = new ArrayList<>();
        services.forEach((name, service) -> {
            Object environment = service.get("environment");
            if (!(environment instanceof Map<?, ?> variables)) {
                return;
            }
            ((Map<String, Object>) variables).forEach((key, value) -> {
                if (key.matches(".*(PASSWORD|SECRET|_USER)$") && !value.toString().startsWith("${")) {
                    literal.add(name + " " + key);
                }
            });
        });
        assertThat(literal).isEmpty();
    }

    // The service and the app read the same .env variable, so they cannot disagree.
    @Test
    void servicesUseTheSamePasswordsAsTheApp() {
        assertThat(env("postgres", "POSTGRES_USER")).startsWith("${SPRING_DATASOURCE_USERNAME");
        assertThat(env("postgres", "POSTGRES_PASSWORD")).startsWith("${SPRING_DATASOURCE_PASSWORD");
        assertThat(env("minio", "MINIO_ROOT_USER")).startsWith("${MINIO_ACCESS_KEY");
        assertThat(env("minio", "MINIO_ROOT_PASSWORD")).startsWith("${MINIO_SECRET_KEY");
    }

    @SuppressWarnings("unchecked")
    private static String env(String service, String variable) {
        Map<String, Object> environment = (Map<String, Object>) services.get(service).get("environment");
        return String.valueOf(environment.get(variable));
    }
}
