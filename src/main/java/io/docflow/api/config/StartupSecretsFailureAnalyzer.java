package io.docflow.api.config;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/**
 * Turns a StartupSecretsException into Spring Boot's "APPLICATION FAILED TO START" report:
 * the list of problems and what to do, without a stack trace. Registered in
 * META-INF/spring.factories.
 */
public class StartupSecretsFailureAnalyzer extends AbstractFailureAnalyzer<StartupSecretsException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, StartupSecretsException cause) {
        int count = cause.problems().size();
        String description = (count == 1 ? "1 setting is" : count + " settings are")
                + " missing or not usable:\n\n- " + String.join("\n- ", cause.problems());
        String action = "Fix these values in your .env file (see .env.example and the README), then restart the app.";
        return new FailureAnalysis(description, action, cause);
    }
}
