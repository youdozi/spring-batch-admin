package org.springframework.batch.admin.sample;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.batch.admin.service.JobService;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.RunIdIncrementer;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit4.SpringRunner;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"spring.security.user.name=integration", "spring.security.user.password=integration-local",
		"server.servlet.context-path=/admin"
})
public class BatchAdminApplicationTests {

	private static final String CONTEXT_PATH = "/admin";

	@LocalServerPort
	private int port;

	@Autowired
	private JobService jobs;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		var uploads = Files.createTempDirectory("batch-admin-http-").toRealPath();
		registry.add("batch.files.upload-dir", uploads::toString);
	}

	@Test
	public void javaConfiguredJobCompletesAndPersistsEachInstance() throws Exception {
		int initial = jobs.countJobInstances("javaJob");
		var first = jobs.launch("javaJob", new JobParametersBuilder().addLong("run", 1L).toJobParameters());
		var second = jobs.launch("javaJob", new JobParametersBuilder().addLong("run", 2L).toJobParameters());
		assertEquals(BatchStatus.COMPLETED, first.getStatus());
		assertEquals(BatchStatus.COMPLETED, second.getStatus());
		assertEquals(initial + 2, jobs.countJobInstances("javaJob"));
		var rejected = jobs.launch("javaJob",
				new JobParametersBuilder().addString("fail", "true").addLong("run", 3L).toJobParameters());
		assertEquals(BatchStatus.FAILED, rejected.getStatus());
	}

	@Test
	public void authenticatedWebFlowRestartsTheSameInstanceAndPersistsBothExecutions() throws Exception {
		var http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		var mapper = JsonMapper.builder().build();
		var login = request(http, "/jobs", "GET", null, null, false);
		assertEquals(302, login.statusCode());
		assertTrue(login.headers().firstValue("location").orElseThrow().endsWith("/login"));
		assertEquals(401, request(http, "/batch/configurations", "GET", null, null, false).statusCode());
		var listing = request(http, "/jobs", "GET", null, null, true);
		assertEquals(200, listing.statusCode());
		assertTrue(listing.body().contains("restartExample"));
		var detail = request(http, "/jobs/restartExample", "GET", null, null, true);
		assertEquals(200, detail.statusCode());
		assertTrue(detail.body().contains("launchForm"));
		var matcher = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)").matcher(detail.body());
		assertTrue(matcher.find());
		String token = matcher.group(1);
		String launch = "/batch/executions?jobname=restartExample";
		assertEquals(200, request(http, "/batch/configurations/restartExample", "GET", null, null, true).statusCode());
		assertEquals(404, request(http, "/batch/executions/99999", "GET", null, null, true).statusCode());
		assertEquals(410, request(http, "/configuration", "GET", null, null, true).statusCode());
		assertTrue(request(http, launch, "POST", "jobParameters=trial%3Dblocked", null, true).statusCode() >= 400);
		assertEquals(404, request(http, "/batch/executions?jobname=missing", "POST", "", token, true).statusCode());
		assertEquals(400, request(http, launch, "POST", "jobParameters=trial%3Dx,missing.Type", token, true).statusCode());
		assertEquals(201, request(http, launch, "POST", "jobParameters=trial%3Dauthenticated", token, true).statusCode());
		var failed = jobs.listJobExecutionsForJob("restartExample", 0, 1).iterator().next();
		var payload = mapper.readTree(request(http, "/batch/executions/" + failed.getId(), "GET", null, null, true).body());
		assertEquals("FAILED", payload.path("status").asString());
		assertEquals("authenticated", payload.path("jobParameters").path("parameters").get(0).path("value").asString());
		assertEquals(200, request(http, "/batch/executions/" + failed.getId() + "?restart=true",
				"PUT", null, token, true).statusCode());
		long instanceId = failed.getJobInstance().getId();
		var history = jobs.getJobExecutionsForJobInstance("restartExample", instanceId).stream().toList();
		assertEquals(2, history.size());
		assertEquals(BatchStatus.COMPLETED, history.get(0).getStatus());
		assertEquals(BatchStatus.FAILED, history.get(1).getStatus());
		assertEquals(failed.getJobParameters(), history.get(0).getJobParameters());
		assertEquals(instanceId, history.get(0).getJobInstance().getId());
		var historyPage = request(http, "/jobs/restartExample/" + instanceId, "GET", null, null, true);
		assertEquals(200, historyPage.statusCode());
		assertTrue(historyPage.body().contains("FAILED"));
		assertTrue(historyPage.body().contains("COMPLETED"));
		long completedId = history.get(0).getId();
		assertEquals(400, request(http, "/batch/executions/" + completedId + "?restart=true",
				"PUT", null, token, true).statusCode());
		assertFalse(request(http, "/jobs/executions/" + completedId, "GET", null, null, true).body().contains("stopForm"));
	}

	@Test
	public void invalidExecutionAndInstanceIdsReturnClientErrorsWithoutRestarting() throws Exception {
		var http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		var malformed = request(http, "/batch/executions/not-numeric", "GET", null, null, true);
		assertEquals(400, malformed.statusCode());
		assertTrue(malformed.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
		var error = JsonMapper.builder().build().readTree(malformed.body()).get(0);
		assertEquals("MethodArgumentTypeMismatchException", error.path("logref").asString());
		assertTrue(error.path("message").asString().contains("executionId"));

		String jobName = "restartExample";
		var failed = jobs.launch(jobName, new JobParametersBuilder().addString("probe", "restartClientErrors").toJobParameters());
		assertEquals(BatchStatus.FAILED, failed.getStatus());
		long instanceId = failed.getJobInstance().getId();
		int instanceCount = jobs.countJobInstances(jobName);
		int executionCount = jobs.countJobExecutionsForJob(jobName);
		String detailPath = "/jobs/executions/" + failed.getId();
		var detail = request(http, detailPath, "GET", null, null, true);
		assertEquals(200, detail.statusCode());
		assertTrue(detail.body().contains("restartForm"));
		String restartForm = "_csrf=" + encode(csrf(detail.body())) + "&restart=Restart";
		var missing = request(http, "/jobs/restartExample/99999/executions", "POST", restartForm, null, true);
		assertEquals(404, missing.statusCode());
		assertTrue(missing.headers().firstValue("Content-Type").orElseThrow().startsWith("text/html"));
		assertTrue(missing.body().contains("There is no such job instance with an execution (99999)"));
		assertEquals(instanceCount, jobs.countJobInstances(jobName));
		assertEquals(executionCount, jobs.countJobExecutionsForJob(jobName));
		assertEquals(BatchStatus.FAILED, jobs.getJobExecution(failed.getId()).getStatus());

		var restarted = request(http, "/jobs/restartExample/" + instanceId + "/executions", "POST", restartForm, null, true);
		assertEquals(200, restarted.statusCode());
		assertTrue(restarted.body().contains("COMPLETED"));
		assertEquals(instanceCount, jobs.countJobInstances(jobName));
		assertEquals(executionCount + 1, jobs.countJobExecutionsForJob(jobName));
		var history = jobs.getJobExecutionsForJobInstance(jobName, instanceId).stream().toList();
		assertEquals(2, history.size());
		assertEquals(BatchStatus.COMPLETED, history.get(0).getStatus());
		assertEquals(failed.getJobParameters(), history.get(0).getJobParameters());
		assertEquals(failed.getId(), history.get(1).getId());
		assertEquals(BatchStatus.FAILED, history.get(1).getStatus());
	}

	@Test
	public void incrementableLaunchKeepsCustomerAndIncrementsSuppliedRunId() throws Exception {
		var http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		String token = csrf(request(http, "/jobs/incrementingExample", "GET", null, null, true).body());
		assertEquals(200, request(http, "/jobs/incrementingExample", "POST",
				form("customer=sample", token), null, true).statusCode());
		var first = jobs.listJobExecutionsForJob("incrementingExample", 0, 1).iterator().next();
		assertEquals(BatchStatus.COMPLETED, first.getStatus());
		assertEquals("sample", first.getJobParameters().getString("customer"));
		assertEquals(Long.valueOf(1), first.getJobParameters().getLong("run.id"));
		assertTrue(first.getJobParameters().getParameter("customer").identifying());
		assertEquals(201, request(http, "/batch/executions?jobname=incrementingExample", "POST",
				"jobParameters=" + encode("customer=sample,run.id=41"), token, true).statusCode());
		var second = jobs.listJobExecutionsForJob("incrementingExample", 0, 1).iterator().next();
		assertEquals(BatchStatus.COMPLETED, second.getStatus());
		assertEquals("sample", second.getJobParameters().getString("customer"));
		assertTrue(second.getJobParameters().getParameter("customer").identifying());
		assertEquals(Long.valueOf(42), second.getJobParameters().getLong("run.id"));
		assertFalse(first.getJobInstance().getId() == second.getJobInstance().getId());
		assertEquals(2, jobs.countJobInstances("incrementingExample"));
	}

	@Test
	public void legacySuffixRoutesRenderJsonAndRss() throws Exception {
		var http = HttpClient.newHttpClient();
		var mapper = JsonMapper.builder().build();
		var execution = jobs.launch("javaJob", new JobParametersBuilder().addString("probe", "legacyViews").toJobParameters());
		String id = Long.toString(execution.getId());
		assertTrue(mapper.readTree(representation(http, "/jobs.json", "application/json")).path("jobs").path("registrations").has("javaJob"));
		assertTrue(mapper.readTree(representation(http, "/home.json", "application/json"))
				.path("feed").path("link").asString().endsWith("/home.json"));
		assertEquals("javaJob", mapper.readTree(representation(http, "/jobs/javaJob.json", "application/json"))
				.path("job").path("name").asString());
		var detail = mapper.readTree(representation(http, "/jobs/executions/" + id + ".json", "application/json"))
				.path("jobExecution");
		assertEquals(id, detail.path("id").asString());
		assertEquals("COMPLETED", detail.path("status").asString());
		assertTrue(detail.path("stepExecutions").has("step1"));
		var rss = representation(http, "/jobs/executions.rss", "text/xml");
		var xml = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new java.io.ByteArrayInputStream(rss.getBytes(StandardCharsets.UTF_8)));
		assertEquals("rss", xml.getDocumentElement().getTagName());
		assertTrue(rss.contains("/jobs/executions/" + id + "</link>"));
	}

	@Test
	public void legacyJsonLinksConnectJobInstanceExecutionsAndStep() throws Exception {
		var http = HttpClient.newHttpClient();
		var mapper = JsonMapper.builder().build();
		var execution = jobs.launch("javaJob",
				new JobParametersBuilder().addString("probe", "followLinks").toJobParameters());
		String instanceId = Long.toString(execution.getJobInstance().getId());
		String executionId = Long.toString(execution.getId());
		String stepId = Long.toString(execution.getStepExecutions().iterator().next().getId());
		String instancePath = "/jobs/javaJob/" + instanceId;
		String executionPath = "/jobs/executions/" + executionId;

		var registration = mapper.readTree(representation(http, "/jobs.json", "application/json"))
				.path("jobs").path("registrations").path("javaJob");
		var job = mapper.readTree(followJsonLink(http, registration.path("resource").asString(), "/jobs/javaJob.json"))
				.path("job");
		assertEquals("javaJob", job.path("name").asString());
		var instance = job.path("jobInstances").path(instanceId);
		assertEquals(1, instance.path("executionCount").asInt());
		var collection = mapper.readTree(followJsonLink(http, instance.path("resource").asString(),
				instancePath + "/executions.json")).path("jobInstance");
		assertEquals(Long.parseLong(instanceId), collection.path("id").asLong());
		assertEquals("javaJob", collection.path("jobName").asString());
		var entry = collection.path("jobExecutions").path(executionId);
		assertEquals("COMPLETED", entry.path("status").asString());
		assertEquals("followLinks,java.lang.String,true", entry.path("jobParameters").path("probe").asString());
		var detail = mapper.readTree(followJsonLink(http, entry.path("resource").asString(),
				executionPath + ".json")).path("jobExecution");
		assertEquals(executionId, detail.path("id").asString());
		assertEquals(collection, mapper.readTree(followJsonLink(http, detail.path("jobInstance").path("resource").asString(),
				instancePath + ".json")).path("jobInstance"));
		var step = detail.path("stepExecutions").path("step1");
		assertEquals(stepId, step.path("id").asString());
		var stepDetail = mapper.readTree(followJsonLink(http, step.path("resource").asString(),
				executionPath + "/steps/" + stepId + ".json"));
		assertEquals(stepId, stepDetail.path("stepExecution").path("id").asString());
		assertEquals("COMPLETED", stepDetail.path("stepExecution").path("status").asString());
		var backlink = stepDetail.path("jobExecution");
		assertEquals(executionId, backlink.path("id").asString());
		assertEquals(detail, mapper.readTree(followJsonLink(http, backlink.path("resource").asString(),
				executionPath + ".json")).path("jobExecution"));
	}

	@Test
	public void legacyJsonInstanceAndStepRoutesRejectInvalidOrUnrelatedIds() throws Exception {
		var http = HttpClient.newHttpClient();
		var mapper = JsonMapper.builder().build();
		var first = jobs.launch("javaJob", new JobParametersBuilder().addString("probe", "firstJsonErrors").toJobParameters());
		var second = jobs.launch("javaJob", new JobParametersBuilder().addString("probe", "secondJsonErrors").toJobParameters());
		String execution = "/jobs/executions/" + first.getId() + "/steps/";
		for (String path : List.of("/jobs/javaJob/99999.json", "/jobs/javaJob/99999/executions.json",
				"/jobs/restartExample/" + first.getJobInstance().getId() + ".json",
				execution + "99999.json", execution + second.getStepExecutions().iterator().next().getId() + ".json",
				"/jobs/executions/99999/steps/" + first.getStepExecutions().iterator().next().getId() + ".json")) {
			var response = request(http, path, "GET", null, null, true);
			assertEquals(path + " " + response.body(), 404, response.statusCode());
			assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
			assertFalse(mapper.readTree(response.body()).path("errors").isEmpty());
		}
		for (String path : List.of("/jobs/javaJob/invalid.json", "/jobs/javaJob/invalid/executions.json",
				execution + "invalid.json", "/jobs/executions/invalid/steps/1.json")) {
			assertEquals(path, 400, request(http, path, "GET", null, null, true).statusCode());
		}
	}

	@Test
	public void launchSuggestsParametersFromRestartOfOlderInstance() throws Exception {
		var first = jobs.launch("restartExample", new JobParametersBuilder()
				.addString("marker", "older").addLong("sampleNumber", 41L, false).toJobParameters());
		var second = jobs.launch("restartExample", new JobParametersBuilder()
				.addString("marker", "newer").addLong("sampleNumber", 99L, false).toJobParameters());
		assertEquals(BatchStatus.FAILED, first.getStatus());
		assertEquals(BatchStatus.FAILED, second.getStatus());
		var restarted = jobs.restart(first.getId());
		assertEquals(first.getJobInstance().getId(), restarted.getJobInstance().getId());
		assertEquals(BatchStatus.COMPLETED, restarted.getStatus());
		var http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		var html = request(http, "/jobs/restartExample", "GET", null, null, true).body();
		var field = Pattern.compile("<textarea[^>]*name=\"jobParameters\"[^>]*>(.*?)</textarea>", Pattern.DOTALL).matcher(html);
		assertTrue(field.find());
		String suggested = field.group(1);
		assertTrue(suggested.contains("marker=older"));
		assertTrue(suggested.contains("sampleNumber=41,java.lang.Long,false"));
		assertFalse(suggested.contains("newer"));
		int before = jobs.countJobExecutionsForJob("restartExample");
		var submitted = request(http, "/jobs/restartExample", "POST",
				form(suggested.replace("marker=older", "marker=copied"), csrf(html)), null, true);
		assertEquals(200, submitted.statusCode());
		assertEquals(before + 1, jobs.countJobExecutionsForJob("restartExample"));
		var latest = jobs.listJobExecutionsForJob("restartExample", 0, 1).iterator().next();
		assertEquals("copied", latest.getJobParameters().getString("marker"));
		assertEquals(Long.valueOf(41), latest.getJobParameters().getLong("sampleNumber"));
		assertFalse(latest.getJobParameters().getParameter("sampleNumber").identifying());
	}

	private String representation(HttpClient http, String path, String contentType) throws Exception {
		var response = request(http, path, "GET", null, null, true);
		assertEquals(response.body(), 200, response.statusCode());
		assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith(contentType));
		return response.body();
	}

	private String followJsonLink(HttpClient http, String link, String path) throws Exception {
		assertEquals("http://127.0.0.1:" + port + CONTEXT_PATH + path, link);
		return representation(http, path, "application/json");
	}

	private String csrf(String html) {
		var token = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)").matcher(html);
		assertTrue(token.find());
		return token.group(1);
	}

	private String form(String parameters, String token) {
		return "_csrf=" + encode(token) + "&origin=job&jobParameters=" + encode(parameters);
	}

	private String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	@TestConfiguration
	static class IncrementingJobConfiguration {

		@Bean
		Job incrementingExample(JobRepository repository, PlatformTransactionManager transactions) {
			var step = new StepBuilder("incrementingStep", repository)
					.tasklet((contribution, context) -> RepeatStatus.FINISHED, transactions).build();
			return new JobBuilder("incrementingExample", repository).incrementer(new RunIdIncrementer())
					.start(step).build();
		}
	}

	private HttpResponse<String> request(HttpClient http, String path, String method,
			String body, String csrf, boolean authenticate) throws Exception {
		var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + CONTEXT_PATH + path))
				.header("Accept", path.startsWith("/batch") ? "application/json" : "text/html")
				.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
		if (authenticate) {
			builder.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(
					"integration:integration-local".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		}
		if (body != null) {
			builder.header("Content-Type", "application/x-www-form-urlencoded");
		}
		if (csrf != null) {
			builder.header("X-CSRF-TOKEN", csrf);
		}
		return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}
}
