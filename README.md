# EventFlow — Event Service

**Event Service** is a Java 21 / Spring Boot 4.1.3 cloud-native microservice in the **EventFlow** platform.

It is the single source of truth for **events and organizer ownership**: authenticated organizers can create, list, inspect, update, cancel, and delete their own events, while peer microservices (`guest-service` and `invitation-service`) verify organizer ownership and retrieve event metadata through a dedicated cluster-internal REST contract.

---

## Table of Contents

1. [Architecture Overview](#architecture-overview)
2. [Project Structure & What Does What](#project-structure--what-does-what)
3. [Used Features & Cloud-Native Best Practices](#used-features--cloud-native-best-practices)
4. [RSO Grading Criteria Implemented (*Kriterij ocenjevanja*)](#rso-grading-criteria-implemented-kriterij-ocenjevanja)
5. [API Contract & Scope Matrix](#api-contract--scope-matrix)
6. [Configuration Reference](#configuration-reference)
7. [Local Development, Testing & CI/CD](#local-development-testing--cicd)

---

## Architecture Overview

Event Service follows **Clean Architecture** and **Database-per-Service** isolation inside the EventFlow microservices ecosystem:

```mermaid
flowchart LR
    Client["Flutter Web / Swagger Client"]
    Gateway["API Gateway - Envoy"]
    UserSvc["User Service :8081 (RS256 JWKS)"]
    GuestSvc["Guest Service :8083"]
    Etcd["etcd"]

    subgraph EventSvc["Event Service :8082"]
        Sec["Security Layer (RS256 JWT + Scopes)"]
        Web["Web Layer (EventController / InternalEventController)"]
        Svc["Service Layer (EventService + EventMapper)"]
        Repo["Repository Layer (Organizer-Scoped JPA)"]
        DynCfg["Dynamic Config (etcd)"]
    end

    EventDB[("PostgreSQL 17: event_db / event_prod_db")]

    Client -->|"REST + Bearer JWT"| Gateway
    Gateway --> Sec
    GuestSvc -->|"GET /internal/events/{id}/ownership"| Sec
    Sec -.->|"Fetch/Cache Public Keys"| UserSvc
    Sec --> Web
    Web --> Svc
    Svc --> Repo
    Svc --> DynCfg
    Etcd -.->|"Live Watch (No Restart)"| DynCfg
    Repo -->|"JDBC + Flyway (event_app)"| EventDB
```

### Key Architectural Principles

- **Bounded Context & Single Writer:** Only Event Service reads or writes `event_db` (`event_prod_db` in production). Peer services never access this database directly and never hold foreign keys into it.
- **Zero-Trust Identity & Non-Disclosure:** Every request validates an RS256 Bearer JWT issued by `user-service`. The organizer's UUID is extracted exclusively from the verified `sub` claim (never from request payloads or client headers). Accessing a missing event or another organizer's event returns `404 Not Found` so resource existence is never leaked.
- **Clean Layer Dependencies (Enforced by ArchUnit):** `web` depends on `service` and `security`, never directly on `repository`. `domain` has zero dependencies on `web` or `service`.

---

## Project Structure & What Does What

```text
eventflow-event-service-1/
├── .github/workflows/ci-cd.yaml           # CI tests (Postgres 17 + Helm lint), dev deploy, manual prod promotion
├── Dockerfile                             # Multi-stage Java 21 JDK build -> non-root JRE runtime (UID 10001)
├── docker-compose.yml                     # Local PostgreSQL 17 database on port 5434
├── pom.xml                                # Spring Boot 4.1.3, Springdoc 3.2, ArchUnit
├── helm/                                  # Kubernetes Helm chart (dev & prod environments)
│   ├── Chart.yaml                         # Chart metadata (v0.1.0)
│   ├── values.yaml                        # Shared defaults, JWT/JWKS config, etcd connection, probes
│   ├── values-dev.yaml                    # Dev DB URL/user (event_db/event_app), Swagger enabled
│   ├── values-prod.yaml                   # Prod DB URL/user (event_prod_db/event_prod_app), 2 replicas, PDB on
│   └── templates/
│       ├── _helpers.tpl                   # Standard Kubernetes label and naming helpers
│       ├── deployment.yaml                # RollingUpdate (maxUnavailable: 0), preStop sleep, securityContext, probes
│       ├── service.yaml                   # ClusterIP Service on port 8082
│       ├── configmap.yaml                 # Static non-secret env config (triggers rollout via checksum/config)
│       └── pdb.yaml                       # PodDisruptionBudget for high availability in production
└── src/
    ├── main/
    │   ├── java/com/eventflow/event/
    │   │   ├── EventServiceApplication.java          # Spring Boot entry point
    │   │   ├── config/
    │   │   │   ├── EventSettings.java                 # JWT, static settings and validated dynamic snapshots
    │   │   │   ├── OpenApiConfig.java                # Springdoc OpenAPI 3 metadata & Bearer JWT security scheme
    │   │   │   └── SecurityConfig.java               # OAuth2 Resource Server, RS256 decoder, scope mapping, permit rules
    │   │   ├── security/
    │   │   │   ├── AudienceValidator.java            # Validates JWT `aud` contains `eventflow-api`
    │   │   │   └── CurrentOrganizerProvider.java     # Extracts & validates organizer UUID from JWT `sub`
    │   │   ├── domain/
    │   │   │   ├── EventEntity.java                  # JPA entity with UUID PK, @Version optimistic lock, UTC timestamps
    │   │   │   └── EventStatus.java                  # Enum: ACTIVE, CANCELLED
    │   │   ├── repository/
    │   │   │   └── EventRepository.java              # Organizer-scoped Spring Data JPA queries
    │   │   ├── service/
    │   │   │   ├── EventService.java                 # Business rules, quotas, pagination caps, ownership verification
    │   │   │   └── EventMapper.java                  # Maps EventEntity -> EventResponse / EventOwnershipResponse
    │   │   └── web/
    │   │       ├── EventController.java              # Public REST CRUD + cancel endpoints (/api/events)
    │   │       ├── InternalEventController.java      # Peer microservice ownership & batch lookup (/internal/events)
    │   │       ├── dto/                              # Immutable Java 21 record DTOs (Create/Update/Response/Page)
    │   │       └── error/                            # Domain exceptions + RFC 9457 GlobalExceptionHandler
    │   └── resources/
    │       ├── application.yaml                      # Spring Boot, HikariCP, Virtual Threads, Actuator, K8s reload config
    │       └── db/migration/
    │           ├── V1__create_events.sql             # Preserved empty placeholder (Azure Flyway checksum compatibility)
    │           └── V2__create_events_table.sql       # Creates `events` table, status check constraint, composite indexes
    └── test/java/com/eventflow/event/
        ├── TestJwtFactory.java                       # Generates real 2048-bit RSA keys, JWKS JSON, and RS256 JWTs
        ├── service/EventServiceTest.java             # Unit tests: CRUD, quotas, dynamic flags, pagination, ownership
        ├── web/EventControllerSecurityTest.java      # WebMvc tests: real RS256 JWT checks (401/403/404/400/503)
        ├── CleanArchitectureTest.java                # ArchUnit tests enforcing layer boundaries
        └── EventServiceIntegrationIT.java            # Full PostgreSQL 17 + Flyway + live HTTP JWKS E2E tests
```

---

## Used Features & Cloud-Native Best Practices

| Area | Technology / Mechanism | What It Does |
|---|---|---|
| **Runtime & Concurrency** | Java 21 Virtual Threads (`spring.threads.virtual.enabled=true`) + HikariCP | High-throughput blocking I/O without per-thread OS stack overhead, paired with bounded DB connection pooling (`DB_POOL_MAX_SIZE`). |
| **Database & Migrations** | PostgreSQL 17 + Flyway + JPA `ddl-auto: validate` + `@Version` | Schema is version-controlled via immutable SQL migrations (`V2__create_events_table.sql`); Hibernate validates schema at startup and optimistic locking prevents lost concurrent updates (`409 Conflict`). |
| **Security (Zero-Trust)** | Spring Security OAuth2 Resource Server + Nimbus RS256 JWKS | Validates cryptographic signature via `JWT_JWKS_URI` independently of `iss`, plus `exp`, `iss`, `aud`, and OAuth2 `scope` claims (`events:read`, `events:write`, plus `guests:*` on internal ownership checks). |
| **API & Error Standards** | Spring MVC + Jakarta Validation + RFC 9457 `ProblemDetail` + Springdoc OpenAPI 3 | Returns standardized `application/problem+json` errors with field-level validation maps, `201 Created` + `Location` headers, bounded pagination, and interactive Swagger UI toggled by `API_DOCS_ENABLED`. |
| **Dynamic Configuration** | EventFlow etcd starter | Validated local snapshots refreshed by prefix watch |
| **Health Probes & Metrics** | Spring Boot Actuator (`/livez`, `/readyz`, `/actuator/prometheus`) | Liveness (`/livez`) checks **only** local process state (never DB, avoiding cascading restarts on DB blips); readiness (`/readyz`) checks process + PostgreSQL; Prometheus endpoint exposes JVM, HTTP, and HikariCP metrics. |
| **Zero-Downtime & Security Hardening** | K8s `RollingUpdate` (`maxUnavailable: 0`), `preStop` sleep (`5s`), `server.shutdown=graceful`, `PodDisruptionBudget`, non-root `securityContext` | Drains in-flight requests cleanly during rollouts/scale-downs, runs as non-root UID `10001` with `ALL` Linux capabilities dropped and `RuntimeDefault` seccomp profile. |
| **Automated Verification** | JUnit 5, Mockito, MockMvc, real RSA JWKS server, ArchUnit, Failsafe `*IT` | Fast unit/security/architecture tests run via `./mvnw test` (no DB required); full PostgreSQL 17 + Flyway E2E tests run via `./mvnw clean verify`. |

---

## RSO Grading Criteria Implemented (*Kriterij ocenjevanja*)

Mapping against `[SLO] Navodila za projekt in kriterij ocenjevanja.pdf`:

| Index | Requirement (*Zahteva*) | Mandatory | Weight | Status in Event Service | How It Is Implemented |
|---:|---|---:|---:|---|---|
| **1** | **Repozitorij** | Da | 2% | Implemented | GitHub repository in `RSOskupina11`, `dev`/`main` branching strategy, complete `README.md`. |
| **2** | **Mikrostoritve in Cloud-native aplikacija** | Da | 5% | Implemented | Independent Spring Boot microservice, 12-Factor stateless design, Clean Architecture enforced by `CleanArchitectureTest`, Kubernetes manifests & multi-stage Dockerfile. |
| **3** | **Podatkovna baza za vsako mikrostoritev** | Da | 3% | Implemented | Dedicated PostgreSQL 17 DB/user (`event_db`/`event_app`, `event_prod_db`/`event_prod_app`), Flyway migrations, zero cross-DB access. |
| **4** | **Dokumentacija** | Da | 3% | Implemented | Architecture diagram, package breakdown, API/scope tables, config reference, local/CI runbook in this `README.md`. |
| **5** | **Dokumentacija API** | Ne | 4% | Implemented | Springdoc OpenAPI 3 (`/swagger-ui.html`, `/v3/api-docs`), Bearer JWT security scheme, DTO schemas, examples, and error responses (`API_DOCS_ENABLED`). |
| **6** | **Cevovod CI/CD** | Ne | 6% | Implemented | `.github/workflows/ci-cd.yaml`: `postgres:17` + `./mvnw clean verify` + Helm lint/template on pushes to `dev` and `main`; commit-SHA Docker build/push to ACR & dev deploy on `main`; manual promotion to prod. |
| **7** | **Helm charts** | Ne | 5% | Implemented | Parameterized `helm/` chart with `values.yaml`, `values-dev.yaml`, `values-prod.yaml`, etcd settings, and production PDB. |
| **8** | **Namestitev v oblak** | Da | 6% | Ready / Configured | Wired for Azure AKS (`rso-cluster`), ACR (`eventflow.azurecr.io`), and Azure PostgreSQL Flexible Server (`eventflow-db`) in `eventflow` & `eventflow-prod`. |
| **11** | **Preverjanje zdravja** | Ne | 5% | Implemented | Actuator `/livez` (DB-free liveness), `/readyz` (DB-aware readiness), and `startupProbe` wired in `helm/templates/deployment.yaml`. |
| **13** | **Izolacija in toleranca napak** | Ne | 6% | Supporting | DB-free liveness isolation, bounded pagination & per-organizer quotas, `503 + Retry-After` kill switch, graceful shutdown, and production PDB (paired with Guest Service's Resilience4j Circuit Breaker/Retry/Bulkhead). |
| **14** | **Upravljanje s konfiguracijo** | Ne | 5% | Implemented | Static ConfigMap, Kubernetes Secrets and validated etcd snapshots |
| **20** | **Zbiranje metrik** | Ne | 6% | Implemented (App Side) | Micrometer Prometheus registry exposing `/actuator/prometheus` with HTTP, JVM, and HikariCP metrics ready for Prometheus/Grafana scraping. |

> **Team-wide / Coordinated Requirements:** `#15 Grafični vmesnik` (Flutter Web), `#18 Event streaming` (NATS JetStream — deferred for coordination with Bojan), `#19 Centralizirano beleženje`, `#23 API Gateway` (Envoy — Bojan), and `#24 IAM/OAuth2/OIDC` (User Service issuer + RS256 JWKS validation in Event/Guest).

---

## API Contract & Scope Matrix

### Public Organizer API (`/api/events`)

| Method | Path | Required Scope | Success | Description |
|---|---|---|---|---|
| `POST` | `/api/events` | `events:write` | `201 Created` | Create an event (`organizerId` derived from JWT `sub`) |
| `GET` | `/api/events?status=&page=&size=` | `events:read` | `200 OK` | List caller's events (paginated, optional `ACTIVE`/`CANCELLED` filter) |
| `GET` | `/api/events/{eventId}` | `events:read` | `200 OK` | Retrieve an owned event (`404` if missing or owned by another user) |
| `PUT` | `/api/events/{eventId}` | `events:write` | `200 OK` | Full replacement of an owned event |
| `PATCH` | `/api/events/{eventId}` | `events:write` | `200 OK` | Partial update of an owned event |
| `POST` | `/api/events/{eventId}/cancel` | `events:write` | `200 OK` | Transition event status to `CANCELLED` |
| `DELETE` | `/api/events/{eventId}` | `events:write` | `204 No Content` | Delete an owned event |

### Cluster-Internal Service Contract (`/internal/events`)

Excluded from public Swagger (`springdoc.paths-to-match: /api/**`) and intended to remain unrouted on the public Envoy gateway.

| Method | Path | Accepted Scopes | Description |
|---|---|---|---|
| `GET` | `/internal/events/{eventId}/ownership` | `events:read`, `guests:read`, `guests:write` | Verifies caller owns `eventId` and returns minimal event summary (`ownedByCaller: true`) |
| `GET` | `/internal/events?ids=uuid1,uuid2` | `events:read`, `guests:read`, `guests:write` | Batch summary lookup (max 50 IDs) scoped to caller, preventing N+1 calls |

---

## Configuration Reference

### Static Parameters & Secrets

| Parameter / Env Var | Source | Default | Purpose |
|---|---|---|---|
| `SERVER_PORT` | ConfigMap / Env | `8082` | HTTP listener port |
| `DB_URL` | ConfigMap / Env | `jdbc:postgresql://localhost:5434/event_db` | PostgreSQL JDBC URL |
| `DB_USERNAME` | ConfigMap / Env | `event_app` | PostgreSQL user |
| `DB_PASSWORD` | K8s Secret (`event-service-db`) | *(required)* | PostgreSQL password (never committed to Git/ConfigMaps) |
| `DB_POOL_MAX_SIZE` | Env | `5` | HikariCP maximum connection pool size (sized for shared Azure PostgreSQL) |
| `JWT_JWKS_URI` | ConfigMap / Env | `http://localhost:8081/.well-known/jwks.json` | User Service JWKS URI (`http://user-service:8081/.well-known/jwks.json` in AKS) |
| `JWT_ISSUER` | ConfigMap / Env | `https://auth.dev.eventflow.example` locally and in dev, `https://auth.eventflow.example` in prod | Expected JWT `iss` claim |
| `JWT_AUDIENCE` | ConfigMap / Env | `eventflow-api` | Expected JWT `aud` claim |
| `API_DOCS_ENABLED` | ConfigMap / Env | `true` (`false` in prod) | Enables/disables `/swagger-ui.html` and `/v3/api-docs` |

### Dynamic Runtime Parameters

Can be changed at runtime without rebuilding or restarting pods:

| Property Key | Default | Bounds | Behavior |
|---|---|---|---|
| `app.events.creation-enabled` | `true` | `boolean` | Operational kill switch; when `false`, `POST /api/events` returns `503 Service Unavailable` + `Retry-After: 60` |
| `app.events.max-events-per-organizer` | `50` | `1..10000` | Caps active events per organizer (`422 Unprocessable Content` when exceeded) |
| `app.events.default-page-size` | `20` | `1..100` | Default `size` for `GET /api/events` |
| `app.events.max-page-size` | `100` | `1..500` | Maximum allowed `size` for `GET /api/events` |

---

## Local Development, Testing & CI/CD

### Run Locally

```bash
# 1. Start local PostgreSQL 17 on port 5434
docker compose up -d

# 2. Fast unit, RS256 JWT security, and ArchUnit tests (no DB required)
./mvnw test

# 3. Full verification including PostgreSQL 17 + Flyway E2E integration tests
DB_PASSWORD=event_local_pass ./mvnw clean verify

# 4. Run the service locally
DB_PASSWORD=event_local_pass \
JWT_JWKS_URI=http://localhost:8081/.well-known/jwks.json \
./mvnw spring-boot:run
```

- **Swagger UI:** `http://localhost:8082/swagger-ui.html`
- **Health Probes:** `http://localhost:8082/livez` and `http://localhost:8082/readyz`
- **Prometheus Metrics:** `http://localhost:8082/actuator/prometheus`

### CI/CD Workflow & Live Config Demo

- **Push to `dev`:** Runs `./mvnw --batch-mode clean verify` against CI `postgres:17` and validates Helm charts (`values-dev.yaml`, `values-prod.yaml`).
- **Push to `main`:** Builds commit-SHA image, pushes to ACR, and deploys via Helm to `eventflow`.
- **Manual workflow dispatch on `main`:** Promotes the verified dev image and matching chart to `eventflow-prod`.

## Shared configuration

Inject EventSettings, which extends the starter's ServiceSettings. Use
`getProperty(key, type)` for static settings and secrets. Spring Environment
resolves placeholders and applies its standard property source precedence.
Use `getDynamic(MAX_EVENTS_PER_ORGANIZER)` for the declared dynamic value.
The two lookups stay independent even when their keys match.
The service snapshot() method calls getDynamic() once to capture a single revision.
JWT validation uses app.security.jwt values and requires nonblank issuer, audience and JWKS URI.
The database password stays in Spring configuration. Boot retains ownership
of DataSource initialization. Never return settings through a controller.

Declare dynamic keys and bounds in EventSettings.dynamicSchema() using typed
descriptors. Put local defaults and environment aliases in application.yaml.
At startup, only declared keys seed the validated dynamic snapshot. Disabling
etcd keeps that snapshot local. Removing a remote key restores its captured
default. Neither getter falls back to the other source. Capture one immutable snapshot for related reads, including pagination.
A bad update preserves the entire previous snapshot. Coordinate changes to the
allowlist with the infrastructure sync schema and both environments.

Before publication, install the reviewed starter locally with
`(cd ../eventflow-common && bash mvnw -B clean install)`.
For focused settings tests run `bash mvnw -B -Dtest=EventSettingsTest test`.
See the starter README for release publication and package permissions.

Use Java 21 and `com.eventflow:configuration-spring-boot-starter:0.1.1`.
The GitHub Packages registry is `https://maven.pkg.github.com/rsoskupina11/eventflow-common`.
Grant this repository read access to both the common parent and configuration package.
This service does not depend on the resilience starter.
Before local builds supply PACKAGES_USER and PACKAGES_TOKEN (classic PAT with
read:packages) through your secret manager. Use the Maven settings below or merge
its github server into your private Maven settings for the other commands in this README.

```bash
./mvnw -s .mvn/github.xml clean verify
docker build --secret id=PACKAGES_USER,env=PACKAGES_USER \
  --secret id=PACKAGES_TOKEN,env=PACKAGES_TOKEN -t event-service:local .
```

Local and test runs use application.yaml defaults unless eventflow.etcd.enabled
is explicitly enabled. Use eventSettings.snapshot() once per operation for related limits. Out-of-range numbers and invalid flags reject the full update.
The Helm deployment uses the event-etcd Secret (username, password and ca.crt)
and reads only /eventflow/dev/event/ or /eventflow/prod/event/. Initial connection
is required in AKS. Later failures keep the last valid snapshot in memory.

Follow the eventflow-infrastructure README before deploying. Seed both environments
first. Change config/dev/event-service.yaml there and push to main for live development
updates. Production sync and image promotion each require a separate main dispatch
with confirm_production=true. Check pod UIDs and restart counts before and after.
