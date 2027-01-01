package org.springframework.batch.admin.sample;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.util.Base64;
import java.util.regex.Pattern;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.batch.admin.service.JobService;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
		"spring.security.user.name=integration", "spring.security.user.password=integration-local"
})
public class BatchAdminApplicationTests {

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

	private HttpResponse<String> request(HttpClient http, String path, String method,
			String body, String csrf, boolean authenticate) throws Exception {
		var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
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
