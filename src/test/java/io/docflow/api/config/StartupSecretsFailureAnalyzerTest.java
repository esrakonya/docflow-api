package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Spring Boot prints a FailureAnalysis as the "APPLICATION FAILED TO START" box instead of a
 * stack trace. The buyer sees the list of problems and what to do.
 */
@ExtendWith(OutputCaptureExtension.class)
class StartupSecretsFailureAnalyzerTest {

    @Test
    void listsEveryProblemAndSaysWhatToDo() {
        StartupSecretsException failure = new StartupSecretsException(List.of(
                "ADMIN_PASSWORD must be set", "JWT_SECRET must be a Base64 value"));

        FailureAnalysis analysis = new StartupSecretsFailureAnalyzer().analyze(new RuntimeException(failure));

        assertThat(analysis).isNotNull();
        assertThat(analysis.getDescription())
                .contains("2 settings")
                .contains("- ADMIN_PASSWORD must be set")
                .contains("- JWT_SECRET must be a Base64 value");
        assertThat(analysis.getAction()).contains(".env").contains("restart");
    }

    // The real thing: start a Spring application with bad settings and read what it prints.
    // This also proves the analyzer is registered in META-INF/spring.factories.
    @Test
    void aFailedStartPrintsTheReport(CapturedOutput output) {
        SpringApplication app = new SpringApplicationBuilder(StartupSecretsCheck.class)
                .web(WebApplicationType.NONE)
                .build();
        // Command-line arguments outrank every other source, including a developer's .env.
        String[] badSettings = {
                "--app.admin.password=short",
                "--docflow.security.jwt.secret=",
                "--docflow.ai.provider=anthropic",
                "--spring.ai.anthropic.api-key=",
                "--storage.type=local"};

        assertThatThrownBy(() -> app.run(badSettings)).rootCause().isInstanceOf(StartupSecretsException.class);
        assertThat(output.getOut() + output.getErr())
                .contains("APPLICATION FAILED TO START")
                .contains("3 settings are missing or not usable")
                .contains("- ADMIN_PASSWORD must be set")
                .contains("- JWT_SECRET must be a Base64 value")
                .contains("- AI_PROVIDER is 'anthropic' but ANTHROPIC_API_KEY is not set")
                .contains("Fix these values in your .env file");
    }
}
