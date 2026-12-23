package io.docflow.api.config;

import java.util.List;

/** Every secret or key that keeps the app from starting, found in one pass. */
public class StartupSecretsException extends IllegalStateException {

    private final List<String> problems;

    public StartupSecretsException(List<String> problems) {
        super("Fix these settings in .env and restart:\n- " + String.join("\n- ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
