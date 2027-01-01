package org.springframework.batch.admin.service;

import java.util.List;
import javax.sql.DataSource;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.configuration.JobRegistry;
import org.springframework.batch.core.configuration.support.JdbcDefaultBatchConfiguration;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.job.parameters.InvalidJobParametersException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.NoSuchJobException;
import org.springframework.batch.core.launch.NoSuchJobExecutionException;
import org.springframework.batch.core.launch.NoSuchJobInstanceException;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@ContextConfiguration(classes = SimpleJobServiceTests.BatchConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
public class SimpleJobServiceTests {

	@Autowired
	private JobService service;

	@Autowired
	private JobRepository repository;

	@Autowired
	private JobRegistry registry;

	@Test
	public void restartsPersistedFailureWithOriginalTypedParameters() throws Exception {
		var parameters = new JobParametersBuilder()
				.addLong("run", 1L).addString("note", "optional", false).toJobParameters();
		var failed = service.launch("retry", parameters);
		assertEquals(BatchStatus.FAILED, failed.getStatus());
		assertThrows(InvalidJobParametersException.class,
				() -> service.restart(failed.getId(), new JobParameters()));
		var restarted = service.restart(failed.getId(), parameters);
		assertEquals(BatchStatus.COMPLETED, restarted.getStatus());
		assertNotEquals(failed.getId(), restarted.getId());
		assertEquals(failed.getJobInstance().getId(), restarted.getJobInstance().getId());
		assertEquals(parameters, service.getJobExecution(restarted.getId()).getJobParameters());
		assertEquals(List.of(restarted.getId(), failed.getId()), service
				.getJobExecutionsForJobInstance("retry", failed.getJobInstance().getId()).stream()
				.map(JobExecution::getId).toList());
	}

	@Test
	public void pagesJobAndStepHistoryAcrossMultipleInstances() throws Exception {
		var one = service.launch("retry", new JobParametersBuilder().addLong("run", 1L).toJobParameters());
		var two = service.launch("retry", new JobParametersBuilder().addLong("run", 2L).toJobParameters());
		service.launch("other", new JobParameters());
		assertEquals(2, service.countJobInstances("retry"));
		assertEquals(one.getJobInstance().getId(), service.listJobInstances("retry", 1, 1).iterator().next().getId());
		assertEquals(3, service.countJobExecutions());
		assertEquals(2, service.countJobExecutionsForJob("retry"));
		assertEquals(two.getId(), service.listJobExecutionsForJob("retry", 0, 1).iterator().next().getId());
		assertEquals(one.getId(), service.listJobExecutionsForJob("retry", 1, 1).iterator().next().getId());
		assertTrue(service.listJobExecutions(10, 1).isEmpty());
		assertTrue(service.listJobExecutionsForJob("retry", 2, 1).isEmpty());
		assertEquals(2, service.countStepExecutionsForStep("retry", "probe*"));
		assertEquals(3, service.countStepExecutionsForStep("*", "probe"));
		assertEquals(List.of("probe"), List.copyOf(service.getStepNamesForJob("retry")));
		var step = service.listStepExecutionsForStep("retry", "probe", 1, 1).iterator().next();
		assertEquals(one.getId(), step.getJobExecution().getId());
		assertEquals(step.getId(), service.getStepExecution(one.getId(), step.getId()).getId());
		assertThrows(NoSuchStepExecutionException.class, () -> service.getStepExecution(two.getId(), step.getId()));
		assertTrue(service.listStepExecutionsForStep("retry", "probe", 10, 1).isEmpty());
	}

	@Test
	public void reportsMissingObjectsAndListsRegistryJobsWithoutHistory() throws Exception {
		assertEquals(List.of("other", "retry"), List.copyOf(service.listJobs(0, 20)));
		assertEquals(2, service.countJobs());
		assertTrue(service.isLaunchable("retry"));
		assertFalse(service.isLaunchable("absent"));
		assertFalse(service.isIncrementable("retry"));
		assertThrows(NoSuchJobException.class, () -> service.launch("absent", new JobParameters()));
		assertThrows(NoSuchJobExecutionException.class, () -> service.getJobExecution(999L));
		assertThrows(NoSuchJobInstanceException.class, () -> service.getJobInstance(999));
		assertThrows(NoSuchJobException.class, () -> service.listJobInstances("absent", 0, 20));
	}

	@Test
	public void stopsAndAbandonsExecutionsThroughBatchOperator() throws Exception {
		var running = repository.createJobExecution("retry", new JobParameters());
		running.setStatus(BatchStatus.STARTED);
		repository.update(running);
		assertEquals(1, service.stopAll());
		assertEquals(BatchStatus.STOPPED, service.getJobExecution(running.getId()).getStatus());

		var stopped = service.getJobExecution(running.getId());
		assertThrows(org.springframework.batch.core.launch.JobExecutionNotRunningException.class,
				() -> service.stop(stopped.getId()));
		assertEquals(BatchStatus.ABANDONED, service.abandon(stopped.getId()).getStatus());
		assertEquals(BatchStatus.ABANDONED, service.getJobExecution(stopped.getId()).getStatus());
	}

	@Test
	public void historicalJobsStayVisibleWhenTheDefinitionIsRemoved() throws Exception {
		var first = service.launch("other", new JobParameters());
		registry.unregister("other");
		assertFalse(service.isLaunchable("other"));
		assertEquals(List.of("other", "retry"), List.copyOf(service.listJobs(0, 20)));
		assertEquals(first.getId(), service.listJobExecutionsForJob("other", 0, 20).iterator().next().getId());
		assertThrows(NoSuchJobException.class, () -> service.restart(first.getId()));
	}

	@Configuration
	static class BatchConfiguration extends JdbcDefaultBatchConfiguration {

		@Bean(destroyMethod = "shutdown")
		DataSource dataSource() {
			return new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2)
					.addScript("classpath:org/springframework/batch/core/schema-h2.sql").build();
		}

		@Bean
		PlatformTransactionManager transactionManager(DataSource dataSource) {
			return new DataSourceTransactionManager(dataSource);
		}

		@Override
		@Bean
		public JobRegistry getJobRegistry() {
			return new org.springframework.batch.core.configuration.support.MapJobRegistry();
		}
		@Bean
		Job retry(JobRepository repository, PlatformTransactionManager transactions) {
			var step = new StepBuilder("probe", repository).tasklet((contribution, context) -> {
				var instance = contribution.getStepExecution().getJobExecution().getJobInstance();
				if (repository.getJobExecutions(instance).size() == 1) {
					throw new IllegalStateException("First attempt");
				}
				return RepeatStatus.FINISHED;
			}, transactions).build();
			return new JobBuilder("retry", repository).start(step).build();
		}

		@Bean
		Job other(JobRepository repository, PlatformTransactionManager transactions) {
			var step = new StepBuilder("probe", repository)
					.tasklet((contribution, context) -> RepeatStatus.FINISHED, transactions).build();
			return new JobBuilder("other", repository).start(step).build();
		}

		@Bean
		JobService jobService(JobRepository repository, JobOperator operator, JobRegistry registry, DataSource dataSource) {
			return new SimpleJobService(repository, operator, registry, dataSource, "BATCH_");
		}
	}
}
