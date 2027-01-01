/*
 * Copyright 2009-2013 the original author or authors.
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
package org.springframework.batch.admin.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.configuration.JobRegistry;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.InvalidJobParametersException;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobExecutionNotRunningException;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.JobRestartException;
import org.springframework.batch.core.launch.NoSuchJobException;
import org.springframework.batch.core.launch.NoSuchJobExecutionException;
import org.springframework.batch.core.launch.NoSuchJobInstanceException;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.NoSuchStepException;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.core.step.ListableStepLocator;
import org.springframework.batch.core.step.Step;
import org.springframework.dao.EmptyResultDataAccessException;

public class SimpleJobService implements JobService {

	private final JobRepository repository;
	private final JobOperator operator;
	private final JobRegistry jobs;
	private final JdbcExecutionHistory history;

	public SimpleJobService(JobRepository repository, JobOperator operator, JobRegistry jobs,
			DataSource dataSource, String tablePrefix) {
		this.repository = repository;
		this.operator = operator;
		this.jobs = jobs;
		this.history = new JdbcExecutionHistory(dataSource, tablePrefix);
	}

	@Override
	public boolean isLaunchable(String name) {
		return jobs.getJobNames().contains(name);
	}

	@Override
	public boolean isIncrementable(String name) {
		var job = jobs.getJob(name);
		return job != null && job.getJobParametersIncrementer() != null;
	}

	@Override
	public JobExecution launch(String name, JobParameters parameters) throws NoSuchJobException,
			JobExecutionAlreadyRunningException, JobRestartException, JobInstanceAlreadyCompleteException,
			InvalidJobParametersException {
		var job = jobs.getJob(name);
		if (job == null) {
			throw new NoSuchJobException("No runnable job named " + name);
		}
		var last = repository.getLastJobExecution(name, parameters);
		if (last != null && (last.getStatus() == BatchStatus.FAILED || last.getStatus() == BatchStatus.STOPPED)) {
			return operator.restart(last);
		}
		var incrementer = job.getJobParametersIncrementer();
		if (incrementer == null) {
			return operator.start(job, parameters);
		}
		// JobOperator.start derives its own parameters for incrementable jobs.
		return operator.run(job, incrementer.getNext(parameters));
	}

	@Override
	public JobExecution restart(Long id) throws NoSuchJobExecutionException, JobRestartException, NoSuchJobException {
		var execution = getJobExecution(id);
		if (!isLaunchable(execution.getJobInstance().getJobName())) {
			throw new NoSuchJobException("No runnable job for execution " + id);
		}
		return operator.restart(execution);
	}

	@Override
	public JobExecution restart(Long id, JobParameters parameters) throws NoSuchJobExecutionException,
			JobRestartException, NoSuchJobException, InvalidJobParametersException {
		if (parameters != null && !parameters.equals(getJobExecution(id).getJobParameters())) {
			throw new InvalidJobParametersException("Restart requires the original job parameters");
		}
		return restart(id);
	}

	@Override
	public JobExecution stop(Long id) throws NoSuchJobExecutionException, JobExecutionNotRunningException {
		operator.stop(getJobExecution(id));
		return getJobExecution(id);
	}

	@Override
	public JobExecution abandon(Long id) throws NoSuchJobExecutionException, JobExecutionAlreadyRunningException {
		return operator.abandon(getJobExecution(id).getId());
	}

	@Override
	public int stopAll() {
		int stopped = 0;
		for (String name : names()) {
			for (JobExecution execution : repository.findRunningJobExecutions(name)) {
				try {
					if (operator.stop(execution)) {
						stopped++;
					}
				}
				catch (JobExecutionNotRunningException ex) {
					// The execution finished while handling the stop request.
				}
			}
		}
		return stopped;
	}

	private Collection<String> names() {
		var names = new LinkedHashSet<>(jobs.getJobNames());
		names.addAll(repository.getJobNames());
		return names;
	}

	private void requireJob(String name) throws NoSuchJobException {
		if (!isLaunchable(name) && !repository.getJobNames().contains(name)) {
			throw new NoSuchJobException("No job named " + name);
		}
	}

	@Override
	public Collection<String> listJobs(int start, int count) {
		return names().stream().sorted().skip(start).limit(count).toList();
	}

	@Override
	public int countJobs() {
		return names().size();
	}

	@Override
	public JobInstance getJobInstance(long id) throws NoSuchJobInstanceException {
		var instance = repository.getJobInstance(id);
		if (instance == null) {
			throw new NoSuchJobInstanceException("No job instance with id=" + id);
		}
		return instance;
	}

	@Override
	public Collection<JobInstance> listJobInstances(String name, int start, int count) throws NoSuchJobException {
		requireJob(name);
		return repository.getJobInstances(name, start, count);
	}

	@Override
	public int countJobInstances(String name) {
		return Math.toIntExact(repository.countJobInstances(name));
	}

	@Override
	public JobExecution getJobExecution(Long id) throws NoSuchJobExecutionException {
		var execution = repository.getJobExecution(id);
		if (execution == null) {
			throw new NoSuchJobExecutionException("No job execution with id=" + id);
		}
		return execution;
	}

	@Override
	public JobParameters getLastJobParameters(String name) throws NoSuchJobException {
		return listJobExecutionsForJob(name, 0, 1).stream().findFirst()
				.map(JobExecution::getJobParameters).orElseGet(JobParameters::new);
	}

	@Override
	public Collection<JobExecution> getJobExecutionsForJobInstance(String name, Long id) throws NoSuchJobException {
		requireJob(name);
		var instance = repository.getJobInstance(id);
		if (instance == null || !name.equals(instance.getJobName())) {
			return List.of();
		}
		return repository.getJobExecutions(instance).stream()
				.sorted(Comparator.comparingLong(JobExecution::getId).reversed()).toList();
	}

	@Override
	public Collection<JobExecution> listJobExecutions(int start, int count) {
		return history.jobExecutionIds(null, start, count).stream().map(repository::getJobExecution).toList();
	}

	@Override
	public int countJobExecutions() {
		return history.countJobExecutions(null);
	}

	@Override
	public Collection<JobExecution> listJobExecutionsForJob(String name, int start, int count) throws NoSuchJobException {
		requireJob(name);
		return history.jobExecutionIds(name, start, count).stream().map(repository::getJobExecution).toList();
	}

	@Override
	public int countJobExecutionsForJob(String name) throws NoSuchJobException {
		requireJob(name);
		return history.countJobExecutions(name);
	}

	@Override
	public Collection<StepExecution> getStepExecutions(Long id) throws NoSuchJobExecutionException {
		return getJobExecution(id).getStepExecutions();
	}

	@Override
	public StepExecution getStepExecution(Long executionId, Long stepId)
			throws NoSuchJobExecutionException, NoSuchStepExecutionException {
		getJobExecution(executionId);
		String missingStep = "No step execution with id=" + stepId + " in execution " + executionId;
		try {
			var step = repository.getStepExecution(stepId);
			if (step != null && step.getJobExecution().getId() == executionId) {
				return step;
			}
		}
		catch (EmptyResultDataAccessException e) {
			throw new NoSuchStepExecutionException(missingStep, e);
		}
		throw new NoSuchStepExecutionException(missingStep);
	}

	@Override
	public Collection<StepExecution> listStepExecutionsForStep(String job, String step, int start, int count)
			throws NoSuchStepException {
		if (countStepExecutionsForStep(job, step) == 0) {
			throw new NoSuchStepException("No step executions for " + step);
		}
		return history.stepExecutionIds(job, step, start, count).stream().map(repository::getStepExecution).toList();
	}

	@Override
	public int countStepExecutionsForStep(String job, String step) {
		return history.countStepExecutions(job, step);
	}

	@Override
	public Collection<String> getStepNamesForJob(String name) throws NoSuchJobException {
		requireJob(name);
		var result = new LinkedHashSet<>(history.stepNames(name));
		if (isLaunchable(name) && jobs.getJob(name) instanceof ListableStepLocator locator) {
			result.addAll(locator.getStepNames());
		}
		return result;
	}
}
