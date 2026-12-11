# OrderFlow — Backend API Quality Platform

**Java 21 · Distributed backend testing · Event-driven reliability**

[Русский](README_RU.md) · [Verification dashboard](https://qa-automation-engineering.github.io/OrderFlow-API-Quality-Platform/) · [Releases](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/releases) · [Architecture](docs/system-architecture.md) · [API](contracts/openapi.yaml) · [Evidence](EVIDENCE_INDEX.md)

[![Build](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/workflows/pr-validation.yml/badge.svg)](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/workflows/pr-validation.yml) [![Full regression](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/workflows/full-regression.yml/badge.svg)](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48614143278)

OrderFlow is a complete synthetic marketplace backend and a Java automation framework. It verifies order creation, inventory reservations, payments, delivery, compensation and recovery across five independent Spring Boot services.

**Language choices:** Java 21 is the language of the five-service backend, domain model and automated test framework. Its static types and shared Spring Boot/JVM ecosystem keep application contracts, domain invariants and integration tests consistent. Python is used for orchestration, acceptance gates and evidence processing, not as the primary language of backend tests.

Release status: v0.1.0 is a draft as of 11 December 2026; the tested source and verification report are already available.

## Verified results

**210 scenarios · 630/630 successful executions · 8/8 controlled service defects detected.**

| Verification | Result |
|---|---:|
| Full distributed regression | 3/3 |
| Failed or skipped scenarios | 0 |
| HTTP operations | 34 |
| PostgreSQL Testcontainers | 29 per run |
| Pact provider verification | 3/3 |
| Core coverage: lines / branches | 96.4% / 88.0% |
| Automation framework coverage | 91.0% / 96.9% |
| Technical acceptance | PASS |

Tested source: [`34e256f`](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/commit/34e256f0830dfabd531586fa3ba5e1fe5c1ced03). [Successful GitHub Actions](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48614143278) · [Machine-readable results](docs/evidence/results.json) · [Scenario evidence](docs/evidence/scenarios.csv). Three executions of the same suite are not 630 unique cases.

## Architecture

~~~mermaid
flowchart TD
    QA[Java automation framework] --> GW[Local HTTP gateway]
    GW --> O[Order]
    GW --> I[Inventory]
    GW --> P[Payment]
    GW --> D[Delivery]
    GW --> N[Notification]
    O -->|gRPC query| I
    O <--> K[(Kafka)]
    I <--> K
    P <--> K
    D <--> K
    K --> N
    O --> OD[(Order DB)]
    I --> ID[(Inventory DB)]
    P --> PD[(Payment DB)]
    D --> DD[(Delivery DB)]
    N --> ND[(Notification DB)]
    I --> R[(Redis)]
    P --> W[Payment simulator]
    N --> S[Notification simulator]
~~~

Service-owned PostgreSQL databases, transactional inbox/outbox, stable message identities, committed saga states and bounded dead-letter recovery. Kafka transport is at-least-once; business effects are deduplicated.

| Application | Quality engineering |
|---|---|
| Java 21 · Spring Boot · gRPC | REST Assured · TestNG · Awaitility |
| Kafka · PostgreSQL · Flyway · Redis | Pact · OpenAPI · JSON Schema · Testcontainers |
| Docker Compose · WireMock · Nginx | Allure · JaCoCo · Checkstyle · SpotBugs |
| Prometheus · Grafana · Jaeger | Python evidence gates · GitHub Actions |

## Engineering cases

| Risk | Verification |
|---|---|
| Uncertain payment | Reconciliation before compensation; one logical capture |
| Concurrent reservations | Stock conservation and row-lock serialization |
| Cancellation versus shipment | Exclusive terminal business outcomes |
| Duplicate messages and requests | Stable identities and transactional inbox |
| Exhausted consumer retries | Durable recovery, quarantine, bounded operator retry |
| Notification-provider failure | Independent order progression and deduplicated recovery |
| Contract drift | OpenAPI compatibility and actual Pact provider verification |
| False confidence in tests | Eight isolated business defects detected by their intended assertions |

## Quick start

Requirements: JDK 21, Docker Compose v2, Python 3 and access to dependency registries. Maven Wrapper included. Run one profile at a time.

~~~bash
git clone https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform.git
cd OrderFlow-API-Quality-Platform
./scripts/run-lab.sh smoke
./scripts/run-lab.sh full
~~~

Windows PowerShell:

~~~powershell
./scripts/run-lab.ps1 -Profile full
~~~

Each run creates an isolated synthetic environment, generates local credentials, runs the selected suite, saves reports and removes its own disposable volumes. See [quick start](docs/quick-start.md) for ports, prerequisites and manual inspection.

## Project structure

| Module | Responsibility |
|---|---|
| `core/` | Domain invariants and order saga |
| `services/` | Five services and shared runtime |
| `contracts/` | REST, events, gRPC and Pact |
| `automation-framework/` | API clients, test data, orchestration, Kafka and SQL validators, diagnostics |
| `tests/` | Functional, integration, contract, E2E, asynchronous, data, resilience and authorization suites |
| `quality-gates/` | Compatibility, controlled-defect and acceptance evidence |
| `infrastructure/`, `monitoring/`, `scripts/` | Reproducible environment and observability |

## Documentation

[System design](docs/system-architecture.md) · [Test architecture](docs/test-architecture.md) · [Test strategy](docs/test-strategy.md) · [API](docs/api-specification.md) · [Event catalog](docs/event-catalog.md) · [Data model](docs/database-model.md) · [State machine](docs/state-machine.md) · [Recovery](docs/recovery-runbook.md) · [CI/CD](docs/ci-cd.md) · [Evidence](EVIDENCE_INDEX.md) · [ADRs](docs/adr/)

MIT license. Synthetic local laboratory; no real payments, external notification delivery or production deployment.
