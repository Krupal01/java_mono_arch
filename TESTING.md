# Testing Guide

This guide covers the automated tests and local checks for the user API, onboarding infrastructure, logs, metrics, and traces.

## Prerequisites

- Java 21
- Docker with Docker Compose
- Allocate about 6 GB or more of memory to Docker for the full local stack
- Run commands from the project root

Start the services:

```shell
docker compose up -d
docker compose ps
```

Wait until PostgreSQL, Redis, and Kafka report healthy before running integration tests. They connect to these local services; they do not replace them with in-memory instances. ELK and Prometheus/Grafana are for observability and are not required by the tests.

## Automated tests

Run the full suite:

```shell
./mvnw clean test
```

Run one scenario by method name:

```shell
./mvnw -Dtest=JavaArchitectureApplicationTests test
./mvnw -Dtest=AuthApiIntegrationTests#registerLoginAndReadOwnProfile test
./mvnw -Dtest=AuthApiIntegrationTests#duplicateRegistrationReturnsConflict test
./mvnw -Dtest=AuthApiIntegrationTests#invalidPasswordReturnsUnauthorized test
./mvnw -Dtest=AuthApiIntegrationTests#failedWelcomeNotificationCompensatesTheUserAndProfile test
```

The scenarios cover:

| Scenario | Expected result |
| --- | --- |
| Application context | Spring starts and the application context loads. |
| Registration and successful onboarding | Registration returns `202`; the user starts as `PENDING`; the Kafka onboarding saga completes; the stored password is hashed; login returns a token; the authenticated profile is returned without a password hash. |
| Duplicate registration | Registering the same email again returns `409 Conflict`. |
| Invalid login | A login attempt with a wrong password returns `401 Unauthorized`. |
| Unauthenticated profile request | `GET /api/users/me` without a bearer token returns `401 Unauthorized`. |
| Onboarding compensation | A simulated notification failure ends in `COMPENSATED` and removes the user's profile and user record. This failure is injected in the test; there is no public API endpoint to trigger it. |

Integration tests create unique email addresses and clean up their database and Redis data after each scenario.

## Manual API workflow

Start the application in another terminal after the Compose services are healthy:

```shell
./mvnw spring-boot:run
```

Check that it is ready:

```shell
curl -i http://localhost:8080/actuator/health
```

### Register and poll the onboarding saga

Register a user. Use a new email address each time:

```shell
curl -i -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"firstName":"Ada","lastName":"Lovelace","email":"ada-test@example.com","password":"correct-horse-battery"}'
```

Expect `202 Accepted` and save the `sagaId` from the response. Registration is asynchronous; poll the status endpoint, replacing `<sagaId>` with that value:

```shell
SAGA_ID='paste-the-saga-id-from-registration'
curl -i "http://localhost:8080/api/onboarding/${SAGA_ID}"
```

The status should eventually become `COMPLETED`. A terminal `COMPENSATED` or `FAILED` status indicates onboarding did not succeed.

### Log in and retrieve the profile

After onboarding is `COMPLETED`, log in:

```shell
curl -sS -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"ada-test@example.com","password":"correct-horse-battery"}'
```

Copy the `accessToken` from the response and use it to request the current user's profile:

```shell
ACCESS_TOKEN='paste-the-access-token-from-login'
curl -i http://localhost:8080/api/users/me \
  -H "Authorization: Bearer ${ACCESS_TOKEN}"
```

Expect `200 OK`, the registered user's details, and no password hash in the response.

### Negative API checks

- Call `GET /api/users/me` without an `Authorization` header; expect `401 Unauthorized`.
- Try logging in with the registered email and an incorrect password; expect `401 Unauthorized`.
- Register the same email a second time; expect `409 Conflict`.
- Try logging in before onboarding completes; login should not succeed until the user's status is `ACTIVE`.

## Infrastructure checks

### Redis notification queue

Run these commands from the project root to inspect Redis:

```shell
docker compose exec -T redis redis-cli DBSIZE
docker compose exec -T redis redis-cli INFO memory
docker compose exec -T redis redis-cli INFO keyspace
docker compose exec -T redis redis-cli --scan
docker compose exec -T redis redis-cli LLEN onboarding:welcome-notification-queue
docker compose exec -T redis redis-cli SCARD onboarding:welcome-notification-ids
docker compose exec -T redis redis-cli LRANGE onboarding:welcome-notification-queue 0 -1
docker compose exec -T redis redis-cli TTL onboarding:welcome-notification-queue
```

`DBSIZE` is the number of keys in the selected Redis database; `INFO memory` reports memory usage. The list contains queued welcome-notification records; the set prevents the same saga from enqueuing more than once. Entries expire after 30 days. This project queues the notification but does not send email. To inspect another key, use `TYPE <key>` followed by the matching command, such as `GET`, `HGETALL`, `LRANGE`, or `SMEMBERS`.

### Kafka onboarding topics

List topics and consumer groups:

```shell
docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server localhost:9092 --list
docker compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server localhost:9092 --list
```

Look for `user-onboarding-commands`, `user-onboarding-events`, and their `.DLT` topics. Check how many records remain in a topic by comparing its earliest and latest offsets:

```shell
docker compose exec -T kafka /opt/kafka/bin/kafka-get-offsets.sh \
  --bootstrap-server localhost:9092 --topic user-onboarding-events --time earliest
docker compose exec -T kafka /opt/kafka/bin/kafka-get-offsets.sh \
  --bootstrap-server localhost:9092 --topic user-onboarding-events --time latest
```

Subtract the earliest offset from the latest offset for each partition; add the partition counts for a topic total. Inspect effective retention settings:

```shell
docker compose exec -T kafka /opt/kafka/bin/kafka-configs.sh \
  --bootstrap-server localhost:9092 --entity-type topics \
  --entity-name user-onboarding-events --describe --all
```

Find `retention.ms` (milliseconds; `604800000` is 7 days) and `retention.bytes` (`-1` means no per-topic byte limit). This project does not override Kafka's defaults. Retention cleanup is segment-based, so records may remain past the configured age until a segment is eligible for deletion.

Check the disk usage of the topic partitions:

```shell
docker compose exec -T kafka /opt/kafka/bin/kafka-log-dirs.sh \
  --bootstrap-server localhost:9092 --describe --broker-list 1 \
  --topic-list user-onboarding-events,user-onboarding-commands
```

To read a small sample of records without changing a consumer group's offsets:

```shell
docker compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic user-onboarding-events \
  --from-beginning --max-messages 10 --timeout-ms 3000
```

Avoid printing records from production topics if their payloads contain sensitive data. The application test `registerLoginAndReadOwnProfile` exercises the successful event flow.

### Logs in ELK

The application writes JSON logs to `logs/java-architecture.json`; Filebeat tails this file and sends the records to Logstash, which indexes them in Elasticsearch.

1. Start the application and make a few API requests.
2. Check that the log shipper and pipeline are running:

   ```shell
   docker compose ps filebeat logstash elasticsearch kibana
   docker compose logs --tail=50 filebeat logstash
   ```

3. Open Kibana at `http://localhost:5601`, create a data view named `java-architecture-*`, select `@timestamp` as the time field, then open **Discover**. Search fields such as `service.name`, `level`, `message`, `traceId`, or `spanId`.

To check the number of indexed log records directly:

```shell
curl -sS 'http://localhost:9200/java-architecture-*/_count?pretty'
```

Elasticsearch and Kibana have security disabled in this local Compose setup; do not expose these ports outside your development machine.

### Prometheus and Grafana

The application permits unauthenticated GET access to `/actuator/prometheus` for the local Prometheus scraper. Check the endpoint directly:

```shell
curl -fsS http://localhost:8080/actuator/prometheus | head
```

Open Prometheus at `http://localhost:9090/targets`; the `java-architecture` target should be **UP**. Grafana is at `http://localhost:3000` (local default login `admin` / `admin`); the provisioned **Java Architecture** dashboard shows request rate, p95 latency, heap usage, and process CPU.

Prometheus targets `host.docker.internal:8080`, because the app runs on the host. If you move the app into Compose, change the target to the app service name, for example `app:8080`.

### Traces in OpenTelemetry

The local OpenTelemetry collector uses a detailed debug exporter, not a tracing UI. Follow its logs:

```shell
docker compose logs -f --since=1m otel-collector
```

Then make an API request from another terminal. The collector output should include `ResourceSpans`, trace IDs, span IDs, and span attributes. The application must be restarted after changing `application.properties`. A healthy collector by itself only confirms it started; it does not confirm that the application exported spans.

The application currently runs on the host, so its default collector URL is `http://localhost:4318/v1/traces`. If you later run the application inside Compose, set `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` to `http://otel-collector:4318/v1/traces`; inside a container, `localhost` refers to that container, not the collector.

## Postman

Import `postman/JavaArchitecture.postman_collection.json` into Postman. Use the Collection Runner to run the collection: it creates a unique email, registers the user, polls onboarding, logs in, and fetches the profile. Running individual requests is also possible after setting the collection variables (`baseUrl`, `testEmail`, `testPassword`, `sagaId`, and `accessToken`).

## Stop local services

```shell
docker compose down
```

This stops the containers and preserves the named data volumes.

To also delete the local databases, Elasticsearch indices, Prometheus history, and Grafana state, run `docker compose down -v`.
