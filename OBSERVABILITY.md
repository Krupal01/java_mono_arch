# Local observability guide

This guide explains how to run and use the monitoring and observability tools configured in this project. The examples assume the application runs on your computer and infrastructure runs in Docker Compose.

## What each tool does

| Tool | Use it for | This project's setup |
| --- | --- | --- |
| ELK (Elasticsearch, Logstash, Kibana) | Search, filter, and analyze individual log events over time | Filebeat reads the app's JSON log file, Logstash sends events to Elasticsearch, and Kibana provides the search UI. |
| Prometheus | Collect and query numeric time-series measurements | Scrapes Spring Boot's `/actuator/prometheus` endpoint every 15 seconds. |
| Grafana | Dashboards and charts over metrics | Uses Prometheus and automatically loads the **Java Architecture** dashboard. |
| OpenTelemetry (OTel) | Standard APIs and protocols for producing and exporting telemetry | Spring Boot exports traces with OTLP to the local OTel Collector. |
| OTel Collector | Receive, process, and export telemetry | Receives OTLP on ports 4317 (gRPC) and 4318 (HTTP); currently prints traces to its own logs using a debug exporter. |

Use **logs** to investigate an individual event, **metrics** to understand trends and rates, and **traces** to follow one operation through instrumented components. They complement one another: metrics can reveal a latency spike, traces can help locate the slow operation, and logs can provide event details.

## Start the local stack

Prerequisites: Java 21, Maven (or use the included Maven wrapper), Docker with Compose, and enough Docker memory for the services. Run commands from the project root.

Start the infrastructure:

```shell
docker compose up -d
docker compose ps
```

Compose starts PostgreSQL, Redis, Kafka, the OTel Collector, Elasticsearch, Kibana, Logstash, Filebeat, Prometheus, and Grafana. Wait for the core services to report healthy/started. Start the application in a second terminal:

```shell
./mvnw spring-boot:run
```

The app must be running to generate application logs and metrics or to export traces. Confirm it is ready:

```shell
curl -i http://localhost:8080/actuator/health
```

### Local URLs and ports

| Service | Address | What to open/check |
| --- | --- | --- |
| Application | `http://localhost:8080` | API and Actuator endpoints |
| Kibana | `http://localhost:5601` | Search logs in Discover |
| Elasticsearch | `http://localhost:9200` | Local Elasticsearch HTTP API |
| Prometheus | `http://localhost:9090` | Query metrics; check **Status → Targets** |
| Grafana | `http://localhost:3000` | Dashboards; local login is `admin` / `admin` |
| OTel Collector | OTLP HTTP `localhost:4318`; OTLP gRPC `localhost:4317` | Receives traces; it has no browser UI in this setup |
| Actuator metrics | `http://localhost:8080/actuator/metrics` | Available metric names; requires an authenticated bearer token in this app |
| Prometheus metrics | `http://localhost:8080/actuator/prometheus` | Scrape-format metrics |

These are local-development settings. The Compose ports are bound to loopback, but Elasticsearch/Kibana security is disabled and the Grafana password is a development default. Do not expose this stack publicly or reuse these credentials in production.

## Follow a request through the tools

1. Generate a request using curl, Postman, or your client. For example:

   ```shell
   curl -i http://localhost:8080/actuator/health
   ```

   Or use the API requests in [TESTING.md](TESTING.md). Use the actual API response to inspect its status, headers, and body.

2. Check the console where `./mvnw spring-boot:run` is running and the JSON file at `logs/java-architecture.json`.

3. Check Prometheus at `http://localhost:9090/targets`. The `java-architecture` target should be **UP**. In the Prometheus query page, try:

   ```promql
   rate(http_server_requests_seconds_count[5m])
   ```

4. Open Grafana at `http://localhost:3000`, sign in, and open **Dashboards → Java Architecture → Java Architecture**. The preconfigured panels show request rate, HTTP p95 latency, JVM heap use, and process CPU.

5. To inspect an individual log, open Kibana at `http://localhost:5601`, create a data view as described below, and search in **Discover**.

6. To inspect exported traces in the current setup, follow the OTel Collector logs while making another request:

   ```shell
   docker compose logs -f --since=1m otel-collector
   ```

   Look for `ResourceSpans`, trace IDs, spans, and attributes in the output.

## Logs with ELK

### How the log pipeline works here

The application writes:

- Human-readable logs to the application console.
- Structured JSON logs to `logs/java-architecture.json`.

Filebeat reads the JSON file from the host-mounted `logs` directory and forwards events to Logstash on port 5044. Logstash writes daily Elasticsearch indices named `java-architecture-YYYY.MM.dd`. Kibana searches those indexed events. The JSON encoder adds service/environment fields; tracing can also add `traceId` and `spanId` fields when available.

The app must have written a log event before there is anything to find. Make a few requests, then check the pipeline:

```shell
docker compose ps filebeat logstash elasticsearch kibana
docker compose logs --tail=50 filebeat logstash
curl -sS 'http://localhost:9200/_cat/indices?v'
curl -sS 'http://localhost:9200/java-architecture-*/_count?pretty'
```

### Configure Kibana and search

1. Open Kibana and choose **Discover**.
2. If Kibana asks for a data view, create one with the pattern `java-architecture-*`.
3. Select `@timestamp` as the time field and create the data view.
4. Set the time picker to a range that includes your test request, such as **Last 15 minutes**.
5. Search or filter by fields such as `level`, `message`, `service.name`, `traceId`, `spanId`, `method`, or `status` when those fields exist in the event.

Example Kibana queries (KQL):

```text
level : "ERROR"
```

```text
service.name : "java-architecture" and level : "ERROR"
```

```text
traceId : "paste-a-trace-id-here"
```

Field availability depends on what the application emits; a query for a missing field returns no matching events. Use the field list in Discover to see the actual indexed fields.

### Request/response logging: what is and is not enabled

This project does **not** currently have an HTTP filter/interceptor that logs every request and response, and it does not log request/response bodies by default. Spring's request metrics are aggregates, not an event-by-event request/response record. To see the exact response for a request, inspect it in curl/Postman or debug the controller in the IDE. To see application events, use the console or Kibana.

Avoid logging credentials, bearer tokens, passwords, cookies, authorization headers, or full request/response bodies: this API handles authentication data and logs are retained/indexed. If you later add access logging, prefer safe metadata only (method, route template, response status, duration, and a correlation/trace ID), and explicitly redact sensitive headers and fields. Do not enable body logging globally in production.

### Different log types

Keep log purpose and access clear. These may be separate indices, datasets, or access policies:

| Log type | Typical content | Operational use |
| --- | --- | --- |
| Application | Lifecycle events, business operation outcomes, dependency failures | Diagnose application behavior |
| Access | Request method, normalized route, status, duration, trace ID | Understand traffic and investigate a particular request |
| Security | Authentication/authorization outcomes and security-relevant events | Detect suspicious activity; never include passwords or tokens |
| Audit | Who performed a sensitive action, what changed, when, and the outcome | Compliance and accountability; apply stricter access and retention controls |
| Diagnostic | Stack traces, thread dumps, profiling details | Short-lived troubleshooting; restrict access because details may be sensitive |

Use structured fields with consistent names and timestamps. Include severity, service, environment, release, trace ID, and a stable route template where applicable. Log exceptions with their cause, but redact request data and secrets. Do not treat ordinary application logs as a tamper-resistant audit trail.

### Check a log pipeline problem

```shell
docker compose logs --tail=100 filebeat logstash elasticsearch
```

Confirm that the app is writing `logs/java-architecture.json`, Filebeat can read it, Logstash is running, Elasticsearch has a `java-architecture-*` index, and Kibana's time range includes the event timestamp.

## Metrics with Prometheus and Grafana

### Where metrics come from

Spring Boot Actuator exposes measurements, and Micrometer's Prometheus registry formats them. Prometheus scrapes the app at `host.docker.internal:8080/actuator/prometheus`; that hostname is used because Prometheus runs in Docker while the application runs on the host. This Prometheus endpoint is permitted without a token by the local security configuration; `/actuator/metrics` requires an authenticated bearer token. Grafana's provisioned Prometheus data source reads from Prometheus.

Check the endpoint and scraper target:

```shell
curl -fsS http://localhost:8080/actuator/prometheus | head
```

Then open `http://localhost:9090/targets`. If the app is up, the `java-architecture` target should be **UP**. Open the Prometheus query page at `http://localhost:9090/graph` and try:

```promql
rate(http_server_requests_seconds_count[5m])
```

```promql
histogram_quantile(
  0.95,
  sum by (le, uri, method) (rate(http_server_requests_seconds_bucket[5m]))
)
```

```promql
sum(jvm_memory_used_bytes{area="heap"})
```

```promql
process_cpu_usage
```

The request metrics include method, route, and status tags. The application enables request duration histograms, which are used by the p95 chart. The preloaded Grafana dashboard refreshes every 15 seconds. Use Prometheus for ad hoc queries and Grafana for a persistent visual overview.

### Reading the main dashboard

- **HTTP requests per second:** rate of handled requests grouped by route, method, and status. Look for sudden changes or unexpected status groups.
- **HTTP p95 latency:** 95% of observed requests in the selected window completed at or below this duration. A rising p95 can reveal slow requests even when average latency seems normal.
- **JVM heap used:** Java heap currently in use. Watch sustained growth and compare with the configured/runtime maximum before diagnosing a leak.
- **Process CPU usage:** process CPU as a fraction from 0 to 1 (the panel is scaled to 0–100%). Sustained high CPU may accompany increased latency.

Prometheus data is retained for 15 days by the Compose configuration. Keep metric labels low-cardinality: do not add user IDs, email addresses, raw URLs with IDs, or request IDs as metric labels. Those values create too many time series; use logs/traces for per-request context.

### If you run the application inside Compose

The current Prometheus target is correct only when the app is on the host. If you later add the app as a Compose service, update `monitoring/prometheus/prometheus.yml` to target the Compose service name, for example `app:8080`, and recreate/reload Prometheus. Similarly, set `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` to `http://otel-collector:4318/v1/traces` for an app container. Inside a container, `localhost` means that same container, not the host or another service.

## Traces with OpenTelemetry

### Current trace path and limitation

Spring Boot is configured to sample all traces locally and export them using OTLP/HTTP to `http://localhost:4318/v1/traces`. The Collector receives them and sends detailed trace data to its debug exporter. Follow its output with:

```shell
docker compose logs -f --since=1m otel-collector
```

Make a request in a separate terminal. A running Collector alone does not prove that the app exported a trace: verify that request activity produces span output. The current setup has **no trace storage or trace-search UI** such as Jaeger or Grafana Tempo. You can inspect trace/span IDs in Collector output and correlate a `traceId` with logs in Kibana when that ID is present. For a searchable trace UI, the Collector needs an additional trace backend/exporter and Grafana or a dedicated tracing UI must be configured; that is not part of this Compose stack.

### Trace concepts

- A **trace** represents one operation, often one inbound request, across instrumented components.
- A **span** represents a timed operation inside that trace, such as handling a server request or making an instrumented client call.
- A **trace ID** identifies the full trace; a **span ID** identifies one span.
- **Context propagation** passes trace context between instrumented services so related spans share a trace ID.
- **Sampling** decides which traces are recorded/exported. This project sets `management.tracing.sampling.probability=1.0`, meaning all traces are sampled locally. High-volume production systems usually choose a smaller or policy-based sample.
- **OTLP** is the OpenTelemetry Protocol used to send telemetry to the Collector.

If no spans appear, check that the application is running, the Collector is healthy, and the app's OTLP endpoint is reachable. The host-run app should use `localhost:4318`; a containerized app should use `otel-collector:4318`. Check the app console and Collector logs for export/configuration errors.

## Production operations: health and service information

### Health, readiness, and liveness

Health answers whether an app or dependency is healthy. **Liveness** answers whether the process should keep running; **readiness** answers whether it should receive new traffic. They are different decisions: a temporary downstream outage should not necessarily cause every app instance to restart.

This project enables Spring Boot's probe indicators. Check the local endpoints:

```shell
curl -i http://localhost:8080/actuator/health
curl -i http://localhost:8080/actuator/health/liveness
curl -i http://localhost:8080/actuator/health/readiness
curl -i http://localhost:8080/actuator/info
```

The app's security rules permit these GET endpoints locally. Health detail is configured as `when-authorized`, so an unauthenticated response may show only the overall status. `/actuator/info` is exposed, but this project does not currently configure build/git metadata, so it may contain little or no version information. In a production deployment, expose detailed health and management endpoints only to authorized monitoring systems on a private management network; do not make health details public.

In Kubernetes, configure separate `startupProbe`, `readinessProbe`, and `livenessProbe` against appropriate endpoints. Set initial delays, timeouts, and failure thresholds based on measured startup and recovery times. Avoid making a liveness probe depend on every remote service: a database outage should not trigger a restart storm. Readiness can include required dependencies when taking traffic without them would be unsafe.

### Service identity and deployment information

Every telemetry signal should identify the service consistently, at minimum with a stable service name, environment, and release/version. For multi-instance deployments, add instance/pod identity to logs and traces; keep unique instance IDs out of metric labels unless the monitoring system specifically needs per-instance series.

The JSON logs currently add `service.name` and an environment field. For production, also provide and verify service version/release and deployment environment values, and use the same identity in OpenTelemetry resources and Prometheus labels. `/actuator/info` only reports details that the app has been configured to publish; do not expose secrets, internal topology, or sensitive build metadata there.

### CPU, memory, JVM threads, and deadlocks

Start with resource dashboards and compare the same time interval:

```shell
docker stats
```

For a Kubernetes cluster, if metrics-server is installed:

```shell
kubectl top nodes
kubectl top pods -n <namespace>
kubectl top pod <pod-name> -n <namespace> --containers
```

`kubectl top` reports recent resource usage, not historical trends. Use Prometheus/Grafana with node, container, and Kubernetes-state metrics for history. This project's Prometheus config only scrapes the Java app; it does not currently collect host, container, or Kubernetes metrics.

Useful application metric queries (metric availability depends on the runtime and registry):

```promql
process_cpu_usage
```

```promql
sum by (area) (jvm_memory_used_bytes)
```

```promql
jvm_threads_live_threads
```

```promql
jvm_threads_states_threads
```

```promql
rate(jvm_gc_pause_seconds_sum[5m])
```

Check sustained CPU saturation, heap usage relative to its maximum, frequent/long GC pauses, and thread counts/states together with request latency and error rate. A thread count alone does not prove a leak. This app enables virtual threads; JVM platform-thread gauges do not necessarily represent the number of virtual threads handling work.

For a live Java thread dump, find the process ID and use the JDK's `jcmd`:

```shell
jcmd -l
jcmd <java-pid> Thread.print -l
```

Look for blocked threads, repeated stacks, lock ownership, and a JVM-reported Java-level deadlock. In Kubernetes, if the application image includes JDK diagnostic tools and permissions allow it:

```shell
kubectl exec -n <namespace> <pod-name> -- jcmd 1 Thread.print -l
```

Some production images contain only a JRE or use a different PID; use an approved ephemeral debug container or your platform's diagnostic procedure in that case. Thread dumps can include sensitive data in stack/local context; store and share them as restricted diagnostics. For intermittent CPU or lock issues, Java Flight Recorder (JFR) can capture time-bounded profiling data; use a controlled duration and secure the resulting recording.

For containerized production, graph both **process/JVM metrics** and **container limits/throttling**. A healthy JVM can still be throttled or OOM-killed by its container limit. Alert on sustained resource pressure and restart counts, not a single brief spike.

## Production operations: Kubernetes and service traffic

### Inspect pods and rollout health

There are no Kubernetes manifests or Kubernetes metrics configured in this repository. These commands apply when the service is deployed to a Kubernetes cluster:

```shell
kubectl get deployments,pods,services -n <namespace>
kubectl get pods -n <namespace> -o wide
kubectl describe pod <pod-name> -n <namespace>
kubectl get events -n <namespace> --sort-by=.lastTimestamp
kubectl rollout status deployment/<deployment-name> -n <namespace>
kubectl rollout history deployment/<deployment-name> -n <namespace>
```

To investigate a running or recently restarted container:

```shell
kubectl logs -n <namespace> <pod-name> --since=15m
kubectl logs -n <namespace> <pod-name> -c <container-name> --follow
kubectl logs -n <namespace> <pod-name> -c <container-name> --previous
```

`--previous` is useful when a container has restarted. Check pod events and readiness before concluding that a deployment is healthy. Use your normal change/approval process for scaling or rollback; do not use a dashboard symptom alone as authorization to change production.

Observability UIs primarily help you **observe and diagnose**; they should not be treated as a substitute for controlled deployment/configuration changes. After approval and with the correct cluster/namespace selected, common Kubernetes controls include:

```shell
kubectl scale deployment/<deployment-name> --replicas=<count> -n <namespace>
kubectl rollout restart deployment/<deployment-name> -n <namespace>
kubectl rollout undo deployment/<deployment-name> -n <namespace>
```

Scaling changes capacity, restarting interrupts/recycles pods, and undo changes the deployed revision. Check the rollout and service health afterward, and follow your team's authorization, canary, and rollback procedures. Prefer declarative GitOps/configuration changes where that is how the cluster is managed; a direct `kubectl` change may be reverted by a controller.

Kubernetes visibility usually needs separate sources: kube-state-metrics for pod/deployment state, kubelet/cAdvisor or an equivalent for container resource usage, node-exporter or cloud metrics for node health, and application `/actuator/prometheus` metrics for service behavior. Configure scrape discovery and RBAC deliberately; none of those cluster integrations are included in this project's local Compose stack.

After those sources are scraped, example Kubernetes queries include:

```promql
kube_pod_status_ready{condition="true"}
```

```promql
sum by (namespace, pod) (
  rate(container_cpu_usage_seconds_total{container!="", image!=""}[5m])
)
```

Exporter labels and metric names differ across Kubernetes distributions. Validate them in Prometheus before adding dashboards or alerts.

### Traffic, errors, latency, and rate limiting

Useful service-level PromQL:

```promql
sum by (method, uri, status) (rate(http_server_requests_seconds_count[5m]))
```

```promql
sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
/
clamp_min(sum(rate(http_server_requests_seconds_count[5m])), 1e-9)
```

```promql
sum(rate(http_server_requests_seconds_count{status="429"}[5m]))
```

The first query shows traffic split by method/route/status; the second estimates the 5xx fraction; the third counts 429 responses when the application or gateway emits them. Confirm your actual metric labels in Prometheus before relying on a query. Use route templates, not raw paths containing IDs, as metric dimensions.

Check which Actuator metrics this app actually has with:

```shell
curl -H 'Authorization: Bearer <access-token>' \
  http://localhost:8080/actuator/metrics
```

The token is required for `/actuator/metrics` by this application's security rules. In production, monitor dependency saturation as well as HTTP behavior: database connection pool usage/wait time, Kafka consumer lag, Redis health/latency, and outbound dependency latency. The exact metric names depend on enabled instrumentation and versions; inspect the metrics endpoint and verify what the Prometheus exporter exposes instead of assuming every integration is present.

Rate limiting is a **traffic-control** policy, usually enforced at an API gateway, ingress, service mesh, or application layer. Define the policy (per identity/IP/API key, endpoint, and/or global), burst behavior, response (`429 Too Many Requests`), and any `Retry-After` behavior. Monitor allowed and rejected request rates, latency, and affected route/client without logging secrets. A large 429 increase can mean an attack, a client bug, or a limit set too low; inspect gateway and application logs before changing policy.

This repository configures a Resilience4j **circuit breaker** for the onboarding notification path. A circuit breaker stops/reduces calls to a failing dependency temporarily; it is not a request rate limiter and does not protect the HTTP API from excessive inbound traffic. Add gateway/application rate limiting separately if the service needs it.

## Production alerting and response

Dashboards help an operator explore; alerts should notify on actionable symptoms with an owner and a runbook. A useful starting model is:

- **Availability:** Are users able to complete critical operations?
- **Latency:** Are critical requests within their latency objective (use p95/p99, not only averages)?
- **Errors:** Are unexpected 5xx responses or dependency failures increasing?
- **Saturation:** Are CPU, memory, GC, thread pools, connection pools, queues, or disk approaching a limit?
- **Data pipeline health:** Are Prometheus targets down, log ingestion delayed, or telemetry exporters dropping data?

Example checks to adapt in Prometheus:

```promql
up{job="java-architecture"} == 0
```

```promql
sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
```

```promql
histogram_quantile(
  0.99,
  sum by (le) (rate(http_server_requests_seconds_bucket[5m]))
)
```

Production alert thresholds and durations must come from the service's traffic patterns, SLOs, and recovery objectives; the examples are queries, not universal alert rules. Avoid paging for every brief spike. Pair alerts with a dashboard link, affected service/route, severity, and a safe first diagnostic action. Alertmanager and notification routing are not configured in this repository.

During an incident: confirm the alert and time window; compare request rate, error rate, latency, resource saturation, and dependency health; inspect a representative trace/log using its trace ID; identify whether the issue is app, dependency, node, or telemetry pipeline; then follow the team's mitigation and escalation process. Preserve evidence and record the time of changes. Do not copy credentials, customer payloads, or unrestricted logs into incident notes.

## Production hardening checklist

The current Compose files are for local learning, not production. Before production use:

- Put Grafana, Kibana, Prometheus, Elasticsearch, and Collector endpoints behind authentication, TLS, network policy, and least-privilege access. Rotate secrets; do not use Compose defaults or commit credentials.
- Keep Actuator on a private management interface/network, expose only required endpoints, and require authentication for detailed health, metrics, and info. Protect Prometheus scrape credentials if the endpoint is not otherwise network-restricted.
- Replace the OTel debug exporter with a durable trace backend/exporter. Configure batching, memory limits, retry/queue behavior, resource attributes, sampling, and exporter health monitoring; do not print every production span to collector logs.
- Use an explicit trace sampling policy based on cost and diagnostic needs. All-traces sampling is useful locally but can be expensive at production traffic levels.
- Use persistent, backed-up storage and retention policies for logs, metrics, traces, and dashboards. Configure Elasticsearch lifecycle/rollover and disk alerts; secure snapshots and test restores. The local 15-day Prometheus retention and local named volumes are not a production backup plan.
- Configure replicas/high availability appropriate to service criticality, and monitor the observability pipeline itself for dropped samples, scrape failures, indexing lag, and storage exhaustion.
- Set resource requests/limits, readiness/liveness/startup probes, graceful shutdown, and autoscaling based on measured behavior. Load-test before selecting limits or alert thresholds.
- Define log redaction, access controls, retention, and audit requirements. Keep security/audit events distinct from debug logs and protect them against unauthorized changes.
- Add SLOs and actionable alert routing; review cardinality, storage, and telemetry cost regularly.

## Start, stop, and inspect services

Useful Compose commands:

```shell
docker compose ps
docker compose logs -f grafana prometheus
docker compose logs -f elasticsearch kibana logstash filebeat
docker compose logs -f otel-collector
docker compose stop grafana
docker compose start grafana
docker compose down
```

`docker compose down` stops and removes the containers but preserves named volumes, so Elasticsearch indices, Prometheus history, Grafana state, and database data remain. **`docker compose down -v` deletes those volumes and their data**; use it only when you intentionally want to reset local state.

## Troubleshooting checklist

| Symptom | Checks |
| --- | --- |
| Kibana has no logs | Make a request; check `logs/java-architecture.json`; inspect Filebeat/Logstash logs; verify an index appears in Elasticsearch; widen Kibana's time range. |
| Prometheus target is **DOWN** | Start the app; curl `/actuator/prometheus` from the host; inspect Prometheus **Status → Targets** and its error; ensure the scrape target is `host.docker.internal:8080` for a host-run app. |
| Grafana dashboard is empty | Confirm Prometheus target is **UP**, choose a suitable time range, and confirm the Prometheus data source is healthy. Generate requests to populate HTTP metrics. |
| No HTTP request metrics | The app needs to be running and receive requests; check Actuator exposure and the `/actuator/prometheus` output. Metrics are sampled by Prometheus every 15 seconds, so allow a short delay. |
| No trace output | Make a request after starting the app; verify the OTLP endpoint and Collector logs; use the host/container endpoint appropriate to where the app runs. |
| Kibana/Grafana page does not load | Check `docker compose ps`, container logs, and whether another local process already uses the configured port. |
| `LogstashEncoder` ClassNotFoundException at app startup | Ensure Maven resolved `logstash-logback-encoder` and that the application runtime classpath includes it; reload Maven and restart the app. |

For general Compose and API testing steps, see [TESTING.md](TESTING.md). For application configuration, see `src/main/resources/application.properties`, `src/main/resources/logback-spring.xml`, `compose.yaml`, `monitoring/prometheus/prometheus.yml`, and `docker/otel-collector-config.yaml`.
