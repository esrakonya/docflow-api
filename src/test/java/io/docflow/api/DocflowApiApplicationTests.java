package io.docflow.api;

import io.docflow.api.config.StartupSecretsCheck;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.assertj.core.api.Assertions.assertThat;

class DocflowApiApplicationTests extends BaseIntegrationTest {

	@Autowired
	private ApplicationContext context;

	@Test
	void contextLoads() {
	}

	// The startup check must be part of the real application, not only of its unit test.
	@Test
	void theSecretsAreCheckedAtStartup() {
		assertThat(context.getBeansOfType(StartupSecretsCheck.class)).hasSize(1);
	}

	// Beans that read the checked settings, or connect with them, must wait for the check.
	// Otherwise one of them can fail first and the buyer sees its error instead of the list.
	@Test
	void beansThatUseTheSettingsWaitForTheCheck() {
		ConfigurableListableBeanFactory beans = ((ConfigurableApplicationContext) context).getBeanFactory();
		for (String name : new String[]{"dataSource", "documentChatClient", "adminUserInitializer"}) {
			assertThat(beans.getBeanDefinition(name).getDependsOn())
					.as(name)
					.contains(StartupSecretsCheck.BEAN_NAME);
		}
	}

}
