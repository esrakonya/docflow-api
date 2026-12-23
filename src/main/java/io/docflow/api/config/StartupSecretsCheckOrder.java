package io.docflow.api.config;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.Arrays;
import java.util.stream.Stream;

/**
 * Makes every DataSource bean depend on StartupSecretsCheck. Without this, Spring may open
 * the database connection (Flyway runs on it) before the check, and when the database
 * rejects the password the buyer sees "password authentication failed" instead of the list
 * of wrong settings.
 */
@Component
public class StartupSecretsCheckOrder implements BeanFactoryPostProcessor {

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        for (String name : beanFactory.getBeanNamesForType(DataSource.class, true, false)) {
            if (!beanFactory.containsBeanDefinition(name)) {
                continue;
            }
            BeanDefinition definition = beanFactory.getBeanDefinition(name);
            String[] dependsOn = definition.getDependsOn() == null ? new String[0] : definition.getDependsOn();
            if (Arrays.asList(dependsOn).contains(StartupSecretsCheck.BEAN_NAME)) {
                continue;
            }
            definition.setDependsOn(Stream.concat(Arrays.stream(dependsOn), Stream.of(StartupSecretsCheck.BEAN_NAME))
                    .toArray(String[]::new));
        }
    }
}
