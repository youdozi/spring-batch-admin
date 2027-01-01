/*
 * Copyright 2013-2014 the original author or authors.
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

package org.springframework.batch.admin.web;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.springframework.batch.admin.domain.NoSuchBatchJobException;
import org.springframework.batch.admin.domain.NoSuchBatchJobInstanceException;
import org.springframework.batch.admin.service.NoSuchStepExecutionException;
import org.springframework.batch.core.job.parameters.InvalidJobParametersException;
import org.springframework.batch.core.converter.JobParametersConversionException;
import org.springframework.batch.core.launch.NoSuchJobException;
import org.springframework.batch.core.launch.JobExecutionNotRunningException;
import org.springframework.batch.core.launch.NoSuchJobExecutionException;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobRestartException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Central class for behavior common to all REST controllers.
 *
 * @author Eric Bottard
 * @author Gunnar Hillert
 * @author Ilayaperumal Gopinathan
 * @author Michael Minella
 * @since 2.0
 */
@ControllerAdvice(assignableTypes = { BatchJobsController.class, BatchJobInstancesController.class,
		BatchJobExecutionsController.class, BatchStepExecutionsController.class, BatchFileController.class })
public class RestControllerAdvice {

	private final Log logger = LogFactory.getLog(this.getClass());

	/*
	 * Note that any controller-specific exception handler is resolved first. So for example, having a
	 * onException(Exception e) resolver at a controller level will prevent the one from this class to be triggered.
	 */

	/**
	 * Handles missing or malformed request arguments.
	 *
	 * @param e exception to be handled
	 *
	 * @return VndErrors see {@link VndErrors}
	 */
	@ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	@ResponseBody
	public List<RestError> onInvalidRequestArgument(Exception e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	/**
	 * Handles the general error case. Report server-side error.
	 *
	 * @param e the exception to be handled
	 *
	 * @return VndErrors see {@link VndErrors}
	 */
	@ExceptionHandler(Exception.class)
	@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
	@ResponseBody
	public List<RestError> onException(Exception e) {
		String logref = logError(e);
		return List.of(new RestError(logref, "Internal server error"));
	}

	@ResponseBody
	@ExceptionHandler
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public List<RestError> onNoSuchJobExecutionException(NoSuchJobExecutionException e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	@ResponseBody
	@ExceptionHandler
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public List<RestError> onJobExecutionNotRunningException(JobExecutionNotRunningException e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	@ResponseBody
	@ExceptionHandler
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public List<RestError> onNoSuchStepExecutionException(NoSuchStepExecutionException e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	private String logDebug(Throwable t) {
		logger.debug("Caught exception while handling a request", t);
		// TODO: use a more semantically correct VndError 'logref'
		return t.getClass().getSimpleName();
	}

	private String logError(Throwable t) {
		logger.error("Caught exception while handling a request", t);
		// TODO: use a more semantically correct VndError 'logref'
		return t.getClass().getSimpleName();
	}

	@ResponseBody
	@ExceptionHandler
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public List<RestError> onJobExecutionAlreadyRunningException(JobExecutionAlreadyRunningException e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	@ResponseBody
	@ExceptionHandler
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public List<RestError> onJobRestartException(JobRestartException e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	@ResponseBody
	@ExceptionHandler
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public List<RestError> onJobInstanceAlreadyCompleteException(JobInstanceAlreadyCompleteException e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	@ResponseBody
	@ExceptionHandler({NoSuchBatchJobException.class, NoSuchJobException.class})
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public List<RestError> onNoSuchJobException(Exception e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	@ResponseBody
	@ExceptionHandler
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public List<RestError> onNoSuchJobInstanceException(NoSuchBatchJobInstanceException e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	@ResponseBody
	@ExceptionHandler({InvalidJobParametersException.class, JobParametersConversionException.class})
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public List<RestError> onJobParametersInvalidException(Exception e) {
		String logref = logDebug(e);
		return List.of(new RestError(logref, e.getMessage()));
	}

	public record RestError(String logref, String message) {
	}
}
