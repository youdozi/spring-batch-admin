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

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.jdbc.core.JdbcTemplate;

final class JdbcExecutionHistory {

	private final JdbcTemplate jdbc;
	private final String instances;
	private final String executions;
	private final String steps;

	JdbcExecutionHistory(DataSource dataSource, String prefix) {
		if (!prefix.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)?")) {
			throw new IllegalArgumentException("Invalid Batch table prefix");
		}
		this.jdbc = new JdbcTemplate(dataSource);
		this.instances = prefix + "JOB_INSTANCE";
		this.executions = prefix + "JOB_EXECUTION";
		this.steps = prefix + "STEP_EXECUTION";
	}

	List<Long> jobExecutionIds(String job, int start, int count) {
		return page("SELECT E.JOB_EXECUTION_ID" + jobs(job) + " ORDER BY E.JOB_EXECUTION_ID DESC",
				start, count, job == null ? new Object[0] : new Object[] { job });
	}

	int countJobExecutions(String job) {
		return jdbc.queryForObject("SELECT COUNT(*)" + jobs(job), Integer.class,
				job == null ? new Object[0] : new Object[] { job });
	}

	private String jobs(String job) {
		return " FROM " + executions + " E" + (job == null ? "" : " JOIN " + instances
				+ " I ON I.JOB_INSTANCE_ID = E.JOB_INSTANCE_ID WHERE I.JOB_NAME = ?");
	}

	List<Long> stepExecutionIds(String job, String step, int start, int count) {
		return page("SELECT S.STEP_EXECUTION_ID" + steps(job, step) + " ORDER BY S.STEP_EXECUTION_ID DESC",
				start, count, pattern(job), pattern(step));
	}

	int countStepExecutions(String job, String step) {
		return jdbc.queryForObject("SELECT COUNT(*)" + steps(job, step), Integer.class, pattern(job), pattern(step));
	}

	List<String> stepNames(String job) {
		return jdbc.queryForList("SELECT DISTINCT S.STEP_NAME" + stepJoin()
				+ " WHERE I.JOB_NAME = ? AND S.STEP_NAME NOT LIKE '%:partition%'", String.class, job);
	}

	private String stepJoin() {
		return " FROM " + steps + " S JOIN " + executions + " E ON E.JOB_EXECUTION_ID = S.JOB_EXECUTION_ID"
				+ " JOIN " + instances + " I ON I.JOB_INSTANCE_ID = E.JOB_INSTANCE_ID";
	}

	private String steps(String job, String step) {
		return stepJoin() + " WHERE I.JOB_NAME " + comparison(job) + " AND S.STEP_NAME " + comparison(step);
	}

	private String comparison(String value) {
		return value.contains("*") ? "LIKE ? ESCAPE '!'" : "= ?";
	}

	private String pattern(String value) {
		return value.contains("*") ? value.replace("!", "!!").replace("%", "!%").replace("_", "!_")
				.replace('*', '%') : value;
	}

	private List<Long> page(String sql, int start, int count, Object... args) {
		if (start < 0 || count < 0) {
			throw new IllegalArgumentException("Invalid page bounds");
		}
		if (count == 0) {
			return List.of();
		}
		return jdbc.query(connection -> {
			PreparedStatement statement = connection.prepareStatement(sql);
			statement.setMaxRows(Math.addExact(start, count));
			for (int i = 0; i < args.length; i++) {
				statement.setObject(i + 1, args[i]);
			}
			return statement;
		}, rows -> {
			for (int i = 0; i < start; i++) {
				if (!rows.next()) {
					return List.of();
				}
			}
			var ids = new ArrayList<Long>();
			while (rows.next()) {
				ids.add(rows.getLong(1));
			}
			return ids;
		});
	}
}
