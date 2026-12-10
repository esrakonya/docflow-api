package io.docflow.api.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

// A negative retention would put the cutoff date in the future and delete every
// file, so the application must refuse to start with it.
class AppPropertiesValidationTest {

    @Configuration
    @EnableConfigurationProperties(AppProperties.class)
    static class PropsConfig {

    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PropsConfig.class);

    @Test
    void negativeRetentionFailsStartup() {
        runner.withPropertyValues("app.storage.retention-days=-5")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure().rootCause().hasMessageContaining("retentionDays"));
    }

    @Test
    void zeroRetentionIsAllowed() {
        runner.withPropertyValues("app.storage.retention-days=0")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AppProperties.class).getStorage().getRetentionDays()).isZero();
                });
    }
}
