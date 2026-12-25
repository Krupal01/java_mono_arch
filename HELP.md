# Getting Started

### Reference Documentation

For further reference, please consider the following sections:

* [Official Apache Maven documentation](https://maven.apache.org/guides/index.html)
* [Spring Boot Maven Plugin Reference Guide](https://docs.spring.io/spring-boot/4.2.1/maven-plugin)
* [Create an OCI image](https://docs.spring.io/spring-boot/4.2.1/maven-plugin/build-image.html)
* [Distributed Tracing Reference Guide](https://docs.micrometer.io/tracing/reference/index.html)
* [Getting Started with Distributed Tracing](https://docs.spring.io/spring-boot/4.2.1/reference/actuator/tracing.html)
* [Resilience4J](https://docs.spring.io/spring-cloud-circuitbreaker/reference/spring-cloud-circuitbreaker-resilience4j.html)
* [Spring Data JPA](https://docs.spring.io/spring-boot/4.2.1/reference/data/sql.html#data.sql.jpa-and-spring-data)
* [Spring Data Redis (Access+Driver)](https://docs.spring.io/spring-boot/4.2.1/reference/data/nosql.html#data.nosql.redis)
* [Spring Boot DevTools](https://docs.spring.io/spring-boot/4.2.1/reference/using/devtools.html)
* [JDBC API](https://docs.spring.io/spring-boot/4.2.1/reference/data/sql.html)
* [Spring for Apache Kafka](https://docs.spring.io/spring-boot/4.2.1/reference/messaging/kafka.html)
* [Liquibase Migration](https://docs.spring.io/spring-boot/4.2.1/how-to/data-initialization.html#howto.data-initialization.migration-tool.liquibase)
* [OAuth2 Client](https://docs.spring.io/spring-boot/4.2.1/reference/web/spring-security.html#web.security.oauth2.client)
* [OpenTelemetry](https://docs.spring.io/spring-boot/4.2.1/reference/actuator/observability.html#actuator.observability.opentelemetry)
* [Spring Security](https://docs.spring.io/spring-boot/4.2.1/reference/web/spring-security.html)
* [HTTP Client](https://docs.spring.io/spring-boot/4.2.1/reference/io/rest-client.html#io.rest-client.restclient)
* [Spring Web](https://docs.spring.io/spring-boot/4.2.1/reference/web/servlet.html)

### Guides

The following guides illustrate how to use some features concretely:

* [Accessing Data with JPA](https://spring.io/guides/gs/accessing-data-jpa/)
* [Messaging with Redis](https://spring.io/guides/gs/messaging-redis/)
* [Accessing Relational Data using JDBC with Spring](https://spring.io/guides/gs/relational-data-access/)
* [Managing Transactions](https://spring.io/guides/gs/managing-transactions/)
* [Securing a Web Application](https://spring.io/guides/gs/securing-web/)
* [Spring Boot and OAuth2](https://spring.io/guides/tutorials/spring-boot-oauth2/)
* [Authenticating a User with LDAP](https://spring.io/guides/gs/authenticating-ldap/)
* [Building a RESTful Web Service](https://spring.io/guides/gs/rest-service/)
* [Serving Web Content with Spring MVC](https://spring.io/guides/gs/serving-web-content/)
* [Building REST services with Spring](https://spring.io/guides/tutorials/rest/)

### Local PostgreSQL

Start the local dependencies from the project directory:

```shell
docker compose up -d
```

This starts PostgreSQL, Redis, Kafka, the OpenTelemetry collector, Elasticsearch, Logstash, Kibana, Filebeat, Prometheus, and Grafana. The application runs on the host and connects to PostgreSQL at `localhost:5432`, Redis at `localhost:6379`, and Kafka at `localhost:9092`.

- Kibana: `http://localhost:5601`
- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3000` (local default login: `admin` / `admin`)
- Elasticsearch: `http://localhost:9200`

The app writes structured JSON logs to `logs/java-architecture.json`; Filebeat ships them through Logstash to Elasticsearch. In Kibana, create a data view named `java-architecture-*` with `@timestamp` as the time field. Prometheus scrapes `/actuator/prometheus`; Grafana provisions a Java Architecture dashboard automatically. The application must be running for logs and metrics to appear.

All observability ports are loopback-bound and the local Elastic stack has security disabled. These settings and default local credentials are for development only; production deployments require authentication, TLS, managed secrets, access controls, and appropriately sized storage/retention. Stop services with `docker compose down`; data remains in named volumes. `docker compose down -v` deletes all local database and observability data.

See [TESTING.md](TESTING.md) for automated test commands, API scenarios, Postman instructions, and checks for Redis, Kafka, metrics, and tracing.


### User API

The Liquibase changelog creates the user, profile, onboarding saga, and outbox tables. User records contain first name, last name, normalized unique email, password hash, status, and creation time. Passwords are never returned by the API.

- `POST /api/auth/register` with `{"firstName":"Ada","lastName":"Lovelace","email":"ada@example.com","password":"a-long-password"}` returns `202 Accepted` with a saga ID. Registration is asynchronous; login is enabled only after onboarding completes.
- `GET /api/onboarding/{sagaId}` returns the onboarding status.
- `POST /api/auth/login` with `{"email":"ada@example.com","password":"a-long-password"}` returns a bearer token.
- `GET /api/users/me` returns the authenticated user's profile. Send the token in `Authorization: Bearer <token>`.

The default JWT secret is for local development only. Set `JWT_SECRET` to a unique secret of at least 32 bytes before deploying; configure `JWT_EXPIRATION_SECONDS` to change the token lifetime.

Import `postman/JavaArchitecture.postman_collection.json` into Postman. Start the app, then run **Register**, check **Onboarding status** until it is `COMPLETED`, then run **Login** and **Get current user**. The collection automatically creates a unique test email and saves the returned bearer token.

Redis backs the user-profile cache and an idempotent welcome-notification queue. The Kafka saga uses a PostgreSQL outbox, profile provisioning, notification queuing, retries, dead-letter topics, and compensating profile/user cleanup. The Redis queue is a local integration point, not an email sender; replace it with a real notification consumer/provider for production.

OpenTelemetry traces are sent to the local collector; Actuator exposes health, metrics, and Prometheus endpoints. Circuit breaker settings for notification queuing are in `application.properties`. Async metrics use a virtual-thread executor (`spring.threads.virtual.enabled=true`, Java 21+). Lombok is enabled as an optional compile-time dependency. See [TESTING.md](TESTING.md) for Redis, Kafka, ELK, Prometheus, Grafana, and trace inspection commands.

