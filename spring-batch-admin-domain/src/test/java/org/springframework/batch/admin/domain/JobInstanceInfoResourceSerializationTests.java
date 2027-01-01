/*
 * Copyright 2014-2015 the original author or authors.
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
package org.springframework.batch.admin.domain;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Date;
import java.util.TimeZone;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.test.util.JsonPathExpectationsHelper;

/**
 * @author Michael Minella
 */
public class JobInstanceInfoResourceSerializationTests extends AbstractSerializationTests<JobInstanceInfoResource> {
	@Override
	public void assertJson(String json) throws Exception {
		new JsonPathExpectationsHelper("$.instanceId").assertValue(json, 1);
		new JsonPathExpectationsHelper("$.jobName").assertValue(json, "job1");

		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].abandonable").assertValue(json, false);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].createDate").assertValue(json, "1969-12-31T18:00:00.000-06:00");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].endTime").assertValue(json, "1969-12-31T18:00:02.000-06:00");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].executionId").assertValue(json, 2);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].exitStatus.exitCode").assertValue(json, "COMPLETE");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].exitStatus.exitDescription").assertValue(json, "Exit Description");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].exitStatus.running").assertValue(json, false);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].jobConfigurationName").assertValue(json, "configName.xml");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].jobId").assertValue(json, 1);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].jobParameters.parameters['foo'].identifying").assertValue(json, true);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].jobParameters.parameters['foo'].type").assertValue(json, "STRING");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].jobParameters.parameters['foo'].value").assertValue(json, "bar");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].lastUpdated").assertValue(json, "1969-12-31T18:00:03.000-06:00");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].name").assertValue(json, "job1");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].restartable").assertValue(json, false);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].startTime").assertValue(json, "1969-12-31T18:00:01.000-06:00");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutionCount").assertValue(json, 1);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stoppable").assertValue(json, false);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].timeZone[1]").assertValue(json, "America/Chicago");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].version").assertValue(json, 1);

		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].commitCount").assertValue(json, 0);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].filterCount").assertValue(json, 0);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].executionId").assertValue(json, 3);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].processSkipCount").assertValue(json, 0);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].readCount").assertValue(json, 0);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].readSkipCount").assertValue(json, 0);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].rollbackCount").assertValue(json, 0);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].stepName").assertValue(json, "step1");
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].terminateOnly").assertValue(json, false);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].writeCount").assertValue(json, 0);
		new JsonPathExpectationsHelper("$.jobExecutions[1].[0].stepExecutions[1].[0].writeSkipCount").assertValue(json, 0);
	}

	@Override
	public void assertObject(JobInstanceInfoResource jobInstanceInfoResource) throws Exception {
		assertEquals(1l, jobInstanceInfoResource.getInstanceId());
		assertEquals("job1", jobInstanceInfoResource.getJobName());
		assertEquals(1, jobInstanceInfoResource.getJobExecutions().size());
		assertEquals("{foo=bar}", jobInstanceInfoResource.getJobExecutions().get(0).getJobParameters().toString());
		assertEquals("job1", jobInstanceInfoResource.getJobExecutions().get(0).getName());
		assertEquals("1969-12-31T18:00:01.000-06:00", jobInstanceInfoResource.getJobExecutions().get(0).getStartTime());
		assertEquals(2l, (long) jobInstanceInfoResource.getJobExecutions().get(0).getExecutionId());
		assertEquals(1, jobInstanceInfoResource.getJobExecutions().get(0).getStepExecutionCount());
		assertEquals(new ExitStatus("COMPLETE", "Exit Description"), jobInstanceInfoResource.getJobExecutions().get(0).getExitStatus());
	}

	@Override
	public JobInstanceInfoResource getSerializationValue() {
		JobInstance jobInstance = new JobInstance(1l, "job1");
		JobExecution jobExecution = new JobExecution(2l, jobInstance, new JobParametersBuilder().addString("foo", "bar").toJobParameters());
		jobExecution.setExitStatus(new ExitStatus("COMPLETE", "Exit Description"));
		jobExecution.setCreateTime(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(0), java.time.ZoneId.systemDefault()));
		jobExecution.setStartTime(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(1000), java.time.ZoneId.systemDefault()));
		jobExecution.setEndTime(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(2000), java.time.ZoneId.systemDefault()));
		jobExecution.setLastUpdated(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(3000), java.time.ZoneId.systemDefault()));
		jobExecution.setStatus(BatchStatus.COMPLETED);
		jobExecution.setVersion(1);
		StepExecution stepExecution = new StepExecution(3l, "step1", jobExecution);
		stepExecution.setLastUpdated(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(5000), java.time.ZoneId.systemDefault()));
		jobExecution.addStepExecutions(Arrays.asList(stepExecution));
		JobExecutionInfoResource jobExecutionInfoResource = new JobExecutionInfoResource(jobExecution, TimeZone.getTimeZone("America/Chicago"));
		jobExecutionInfoResource.setStepExecutions(Arrays.asList(new StepExecutionInfoResource(stepExecution, TimeZone.getTimeZone("America/Chicago"))));

		return new JobInstanceInfoResource(jobInstance, Arrays.asList(jobExecutionInfoResource));
	}
}
