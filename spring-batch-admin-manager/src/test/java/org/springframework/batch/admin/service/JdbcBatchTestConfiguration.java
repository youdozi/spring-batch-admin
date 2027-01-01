package org.springframework.batch.admin.service;

import java.nio.file.Files;
import java.io.IOException;
import javax.sql.DataSource;

import org.springframework.batch.core.configuration.JobRegistry;
import org.springframework.batch.core.configuration.support.JdbcDefaultBatchConfiguration;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.test.JobRepositoryTestUtils;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = true)
public class JdbcBatchTestConfiguration extends JdbcDefaultBatchConfiguration {

	@Bean(destroyMethod = "shutdown")
	DataSource dataSource() {
		return new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2)
				.addScript("classpath:org/springframework/batch/core/schema-h2.sql")
				.addScript("classpath:business-schema-h2.sql").build();
	}

	@Bean
	PlatformTransactionManager transactionManager(DataSource dataSource) {
		return new DataSourceTransactionManager(dataSource);
	}

	@Override
	@Bean(name = {"jobRegistry", "batchAdminJobRegistry"})
	public JobRegistry getJobRegistry() {
		return new MapJobRegistry();
	}

	@Bean
	JobService jobService(JobRepository repository, JobOperator operator, JobRegistry registry, DataSource dataSource) {
		return new SimpleJobService(repository, operator, registry, dataSource, "BATCH_");
	}

	@Bean
	JobRepositoryTestUtils jobRepositoryTestUtils(JobRepository repository) {
		return new JobRepositoryTestUtils(repository);
	}

	@Bean
	static PropertySourcesPlaceholderConfigurer batchTestProperties() throws IOException {
		var properties = new java.util.Properties();
		var files = Files.createTempDirectory("batch-admin-test-").toRealPath();
		properties.setProperty("batch.files.upload-dir", files.toString());
		properties.setProperty("batch.database.incrementer.class", "org.springframework.jdbc.support.incrementer.H2SequenceMaxValueIncrementer");
		properties.setProperty("batch.job.configuration.file.dir", files.resolve("config").toString());
		var configurer = new PropertySourcesPlaceholderConfigurer();
		configurer.setProperties(properties);
		return configurer;
	}
}
