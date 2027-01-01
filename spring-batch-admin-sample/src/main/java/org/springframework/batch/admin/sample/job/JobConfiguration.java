/*
 * Copyright 2014 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.batch.admin.sample.job;

import org.springframework.batch.admin.sample.ExampleItemReader;
import org.springframework.batch.admin.sample.ExampleItemWriter;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
public class JobConfiguration {

	@Bean
	@StepScope
	public ExampleItemReader itemReader() {
		return new ExampleItemReader();
	}

	@Bean
	@StepScope
	public ExampleItemWriter itemWriter(@Value("#{jobParameters['fail']}") Boolean fail) {
		var writer = new ExampleItemWriter();
		writer.setFail(Boolean.TRUE.equals(fail));
		return writer;
	}

	@Bean
	public Step step1(JobRepository repository, PlatformTransactionManager transactionManager,
			ExampleItemReader reader, ExampleItemWriter writer) {
		return new StepBuilder("step1", repository).<String, Object>chunk(5)
				.transactionManager(transactionManager).reader(reader).writer(writer).build();
	}

	@Bean
	public Job javaJob(JobRepository repository, Step step1) {
		return new JobBuilder("javaJob", repository).start(step1).build();
	}
}
