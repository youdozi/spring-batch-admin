package org.springframework.batch.admin.sample.job;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
class RestartJobConfiguration {

	@Bean
	Job restartExample(JobRepository repository, PlatformTransactionManager transactionManager) {
		var step = new StepBuilder("businessStep", repository).tasklet((contribution, context) -> {
			var execution = contribution.getStepExecution().getJobExecution();
			if (repository.getJobExecutions(execution.getJobInstance()).size() == 1) {
				throw new IllegalStateException("Intentional first-attempt failure");
			}
			return RepeatStatus.FINISHED;
		}, transactionManager).build();
		return new JobBuilder("restartExample", repository).start(step).build();
	}
}
