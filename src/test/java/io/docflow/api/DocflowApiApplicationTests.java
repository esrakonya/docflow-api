package io.docflow.api;

import io.docflow.api.config.DatabasePasswordCheck;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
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
	void theDatabasePasswordIsCheckedAtStartup() {
		assertThat(context.getBeansOfType(DatabasePasswordCheck.class)).hasSize(1);
	}

}
