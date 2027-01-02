# Migrating to Spring Cloud Data Flow

[Spring Cloud Data Flow](https://cloud.spring.io/spring-cloud-dataflow/) is a microservices
orchestration tool used to deploy Spring Boot applications (or Docker images) as either
[streams](http://docs.spring.io/spring-cloud-dataflow/docs/current/reference/htmlsingle/#spring-cloud-dataflow-streams) or [tasks](http://docs.spring.io/spring-cloud-dataflow/docs/current/reference/htmlsingle/#spring-cloud-dataflow-task).  In the migration of Spring Batch Admin use cases to Spring Cloud Data 
Flow, this document will outline the differences between Spring Batch Admin and Spring
Cloud Data Flow and walk through what is needed to migrate from Spring Batch Admin to 
Spring Cloud Data Flow.

## What's different between Spring Batch Admin and Spring Cloud Data Flow?

Spring Batch Admin is a legacy web application that is used to orchestrate 
[Spring Batch](https://projects.spring.io/spring-batch/) jobs.  It does this by packaging
the batch jobs and the code for Spring Batch Admin into a single WAR file and deploying 
that onto a servlet container.  Running there, a user can navigate a provided web based UI
that allows users to launch jobs that were deployed with the application as well as monitor
them (data provided via Spring Batch's job repository).

Spring Cloud Data Flow is a server (a Spring Boot application by itself) that [orchestrates independent microservices on a 
platform](http://docs.spring.io/spring-cloud-dataflow/docs/current/reference/htmlsingle/#architecture).  In the Spring Batch use case, each batch job is packaged as an independent Spring
Boot über jar that is registered with Spring Cloud Data Flow. From there, a user can 
orchestrate their jobs by launching them via the provided web based UI, an interactive 
shell, or via a set of REST endpoints directly.  Spring Cloud data flow [supports a number
of platforms](http://cloud.spring.io/spring-cloud-dataflow/#platform-implementations) for 
running batch jobs on including CloudFoundry, Kubernetes, and YARN. For 
the purpose of migrating existing Spring Batch Admin users Local is supported in limited 
production use cases.

There are a few differences between Spring Batch Admin and Spring Cloud Data Flow when
comparing them for Spring Batch Admin use cases:

1. **Packaging -** Spring Batch Admin packages the Spring Batch jobs you want to run within a
WAR file as a single monolith.  While the ability to upload new XML configuration files is
a feature within Spring Batch Admin, it's use is limited given there is no ability to 
upload additional code.  With Spring Cloud Data Flow, the batch jobs are packaged independently 
from the orchestration server, they are entirely two different entities, which allows for 
more flexibility.  The Spring Cloud Data Flow
 approach does not require a re-deploy every time a batch job is to be added or modified.
2. **Execution Model -** Spring Batch Admin executes the batch jobs within the JVM the web 
application is running in.  All batch jobs share the same memory heap, etc.  This can lead to 
issues like noisy neighbors, etc.  Spring Cloud Data Flow executes each batch job in an 
independent JVM.  When used with CloudFoundry or Kubernetes, each batch job is run within it's 
own container and is completely isolated from not only the other batch jobs, but the 
orchestration server itself as well.  When run with the Local deployer, new JVMs are 
launched on the same machine, again with their own independent memory heap, etc.  These 
finite JVMs and containers in Spring Cloud Data Flow are called tasks.  
[Spring Cloud Task](http://cloud.spring.io/spring-cloud-task/) adds additional 
functionality to Spring Batch that allows Spring Batch jobs to work with Spring Cloud Data 
Flow.
3.  **Interaction options -** Spring Batch Admin has a web based UI and a set of REST 
endpoints that can be used to execute and monitor jobs.  Spring Cloud Data Flow provides 
not only a web based UI and REST API to execute and monitor jobs, but also an [interactive 
shell](http://docs.spring.io/spring-cloud-dataflow/docs/current/reference/htmlsingle/#shell) to orchestrate jobs.  It also provides a DSL and drag and drop UI for orchestrating 
complex flows of jobs ([execute jobs B and C after A completes, execute job D after both B
and C complete, etc](http://docs.spring.io/spring-cloud-dataflow/docs/current/reference/htmlsingle/#_composed_tasks_dsl)).  
[![Composed Tasks on Spring Cloud Data Flow](https://img.youtube.com/vi/KT_4kVcyfRA/0.jpg)](https://www.youtube.com/watch?v=KT_4kVcyfRA)
4.  **Customization options -** Spring Batch Admin was designed to be customizable.  It 
provided documentation not only on how to configure your own component overrides, but also
customize the UI.  Spring Cloud Data Flow is a bit more rigid in that respect.  There are
some features you can turn off via feature toggles (turn of the stream functionality for 
example), but the Angular based web UI is not intended to be extensively customized 
without forking the repository and making deeper modifications or building your own 
dashboard via the provided REST APIs.

## Migrating from Spring Batch Admin to Spring Cloud Data Flow

With the above in mind, the steps for migrating from Spring Batch Admin to Spring Cloud
Data Flow are rather straightforward.

1. **Read the Spring Cloud Data Flow reference documentation -** Given the differences in 
packaging, execution model, and interaction options it will make the migration much easier
after fully understanding how Spring Cloud Data Flow works.
2. **Repackage your batch jobs as Spring Boot über jars (or Docker containers) -** If using 
either the CloudFoundry or Local derivatives of Spring Cloud Data Flow, you'll want to 
repackage your Spring Batch jobs as Spring Boot über jars with the `@EnableTask` 
annotation from the [Spring Cloud Task](http://cloud.spring.io/spring-cloud-task/) project 
added (this annotation allows Spring Cloud Data Flow to work with Spring Batch natively).
If you are going to be using the Kubernetes variant of Spring Cloud Data Flow, you'll want
to package your batch jobs as über jars that are then wrapped in a Docker image.
3. **Register your batch jobs with Spring Cloud Data Flow -** Once you have Spring Cloud Data Flow
running, you'll need to register the jar files or Docker images with the server.  The 
Spring Cloud Data Flow documentation walks through how to do this 
[here](http://docs.spring.io/spring-cloud-dataflow/docs/1.2.2.RELEASE/reference/htmlsingle/#_registering_a_task_application).
4. **Launch your Spring Batch Jobs as tasks -** Once the batch jobs are registered, you can launch 
them as tasks.  Tasks are nothing more than a microservice that has an expected end (as 
all batch jobs do).  In the Spring Batch Admin use cases, think of them as a separate JVM
that will shut down once your job is complete.

## Spring Boot 4

The Boot sample uses JDK 21, Spring Boot 4.2.1 and its managed Spring Batch 6.1.1.
Build and run the complete test suite with `mvn clean verify` using Maven 3.9 or later.

Copy `spring-batch-admin-sample/target/spring-batch-admin-sample-2.0.0.BUILD-SNAPSHOT.jar`
outside the Maven build directory before running it. Start the copy with
`java -jar /path/to/copy.jar --batch.files.upload-dir=/path/to/private-directory`.
The sample binds to loopback by default and uses an embedded in-memory H2
repository. Open `http://127.0.0.1:8080/jobs` and sign in as `user` with the
generated development password from the startup log. Launch `restartExample`
with `probe=example`, open its failed execution, and select Restart. Both
executions should appear on the same instance history. Keep CSRF protection
enabled for browser and API mutations. When integrating the library into an
existing application, expose `@EnableBatchAdmin` only in an authenticated
administrative web context and configure an application-private file directory.

### Batch metadata

Use a fresh Batch 6 JDBC schema for a new installation. Before connecting to
an existing database, back it up and validate the complete upgrade path from
its actual Batch schema version on a copy. Batch 3 stores parameters in typed
columns such as `TYPE_CD` and `KEY_NAME`. Batch 6 uses `PARAMETER_NAME`,
`PARAMETER_TYPE` and `PARAMETER_VALUE` and has additional timestamp and sequence
changes. Existing serialized execution contexts also require a serializer and
data compatibility plan before restarting historical executions. Follow the
[Batch 5](https://github.com/spring-projects/spring-batch/wiki/Spring-Batch-5.0-Migration-Guide)
and [Batch 6](https://github.com/spring-projects/spring-batch/wiki/Spring-Batch-6.0-Migration-Guide)
migration guides for the relevant database. The sample initializes only
embedded schemas. For an external repository, align the Batch table prefix and
supply Admin with the same JDBC data source as the job repository.

#### Rehearsing a PostgreSQL metadata upgrade

The Spring Batch migration guides recommend completing or abandoning failed
executions in their source version before the corresponding major upgrade.
See the historical data access notes for
[Batch 5](https://github.com/spring-projects/spring-batch/wiki/Spring-Batch-5.0-Migration-Guide#historical-data-access-implications)
and [Batch 6](https://github.com/spring-projects/spring-batch/wiki/Spring-Batch-6.0-Migration-Guide#historical-data-access-implications).

1. Rehearse against disposable PostgreSQL copies with the source and target
   Batch runtimes available. Capture a consistent logical backup of the
   metadata schema and data before applying any DDL. Restore it into a
   separate database and check the instance, execution and step IDs, job keys,
   typed parameter values, identifying flags, both context tables, and
   sequence positions. Use the source runtime to verify lookup by job name
   and identifying parameters. Keep that baseline intact.
2. Select the PostgreSQL migration scripts for the actual source schema.
   The rehearsal applied the
   [5.0 script bundled with Batch 6.1.1](https://github.com/spring-projects/spring-batch/blob/v6.1.1/spring-batch-core/src/main/resources/org/springframework/batch/core/migration/5.0/migration-postgresql.sql)
   and then the
   [bundled 6.0 script](https://github.com/spring-projects/spring-batch/blob/v6.1.1/spring-batch-core/src/main/resources/org/springframework/batch/core/migration/6.0/migration-postgresql.sql).
   The 5.0 DDL drops `DATE_VAL`, `LONG_VAL`, and `DOUBLE_VAL` and changes
   the parameter columns. Capture the original values before those drops.
   It also adds step `CREATE_TIME` with an epoch default and makes step
   `START_TIME` nullable. The 6.0 DDL renames `BATCH_JOB_SEQ` to
   `BATCH_JOB_INSTANCE_SEQ`. Check that the renamed sequence and the job
   and step execution sequences will allocate IDs above the existing rows.
3. Validate historical data with the target runtime. A usable parameter
   row needs the fully qualified Java type, a value that the configured
   Batch converter can read, and the original identifying flag. Establish
   the source time zone before interpreting legacy date values. Check that
   the configured execution context serializer can read both job and step
   contexts, and that the target key generator resolves the identifying
   parameters to the existing instance.
4. Start Boot against the rehearsed repository with the PostgreSQL JDBC
   driver on its runtime classpath and
   `spring.batch.jdbc.initialize-schema=never`. Keep job auto-launch disabled
   during verification. In the authenticated Admin UI, open the failed
   execution and its instance history. Compare the execution detail under
   `/batch/executions/{executionId}` with the stored parameters and context.
5. Before selecting Restart, isolate the job's business data sources, file
   and output paths, external APIs and queues, and any other writable
   destinations as well as the metadata repository. Use test-only
   credentials and verify that the job routes to nonproduction destinations.
   If you cannot verify those routes, use a synthetic job with isolated
   test dependencies.
   With the matching job definition registered, use Restart on the
   disposable copy and verify the same instance ID, a new execution ID and
   chronological `FAILED` then `COMPLETED` history. Check that both context
   records carry the expected application checkpoint values and that the
   unrelated completed history is still readable.

A synthetic rehearsal used a real Batch 3.0.3.RELEASE runner and a
loopback PostgreSQL 16.10 database. A separate clone rejected the
[original Batch 5.0.0 PostgreSQL script](https://github.com/spring-projects/spring-batch/blob/v5.0.0/spring-batch-core/src/main/resources/org/springframework/batch/core/migration/5.0/migration-postgresql.sql)
at `MODIFY COLUMN`. The corrected bundled scripts let the Boot 4.2.1 sample
with Batch 6.1.1 start. Historical UI and REST reads still returned HTTP 500
because the DDL left legacy type labels such as `STRING`. Restoring parameter
types and values exposed a second error when the default Base64 serializer
encountered legacy XStream JSON.

The successful fixture used a one-time supplemental conversion. It recovered
typed values from the baseline, used UTC for the legacy date, encoded the
known short XStream/Jettison job and step maps with the Batch 6 default
serializer, and recalculated keys with the Batch 6 key generator while
retaining the instance IDs. Instance 2 retained execution 2 (`FAILED`) and
gained execution 3 (`COMPLETED`). The identifying parameters, a non-identifying
parameter, and the job and step checkpoint values survived. The Boot sample
does not read the saved cursor during business processing.

This result covers one synthetic legacy execution per instance. Production
data, custom serializers, long contexts stored separately from the short
context, and multiple historical executions per instance were outside the
rehearsal. The rehearsal DDL and fixture conversion are non-idempotent.
For every repeat, restore the original pre-migration snapshot into a fresh
disposable database. Discard partially migrated and previously migrated
copies. Follow the upstream guidance above when planning the upgrade of
failed jobs.

### Compatibility

`@EnableBatchAdmin` imports the Admin web configuration and uses the host
`JobRepository` and `JobOperator`. JVM jobs registered as Spring beans are
available to launch. HTTP routes under `/jobs` and `/batch` remain the primary
UI and REST entry points. The Boot JSON mapper exposes typed parameters as
records, HATEOAS links and page metadata use their current representation, and
the former JSR-352 configuration-name field has no value for Batch 6 jobs.
Restart uses the stored identifying parameters for the selected execution.
The sample runs jobs synchronously with its default operator; hosts can
configure their own Batch task executor.

The legacy sample WAR and its separate servlet/root XML contexts are retired.
Run the executable Boot sample or import `@EnableBatchAdmin` in a Boot web
application. JSR-352 jobs must be rewritten as Spring Batch jobs and registered
as Spring beans. The configuration upload routes `/configuration` and
`/job-configuration` return HTTP 410 in the Admin web context. Deploy job
configuration as part of the application.

HTTP Invoker remote steps are retired. Migrate those jobs to a supported
Spring Batch remote partitioning or messaging configuration before moving them
to this version. The Boot annotation does not automatically import the legacy
JMX or Spring Integration graphs. Existing users can explicitly configure
`BatchMBeanExporter` with the current JobService, or wire an Integration
`JobLaunchingMessageHandler` to their Batch 6 JobOperator. The old dynamic
configuration loader is outside the supported web entry point.
