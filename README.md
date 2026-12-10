# OrderFlow — Backend API Quality Platform

A Java 21 engineering repository for testing the correctness of a synthetic distributed order-processing system. The central engineering concern is not HTTP status coverage, but preservation of business invariants across asynchronous service boundaries, retries, uncertain payment outcomes and compensation.

**Development status: 0.1.0-SNAPSHOT — release candidate, not an accepted stable release.** The previous exact revision `e5a333c` completed three real full-stack regressions and eight service-level defect experiments. The current candidate adds explicit order lifecycle transitions, durable DLT recovery, bounded operator retry and a local notification acknowledgement sink. New source counts are not results until the new exact-revision CI completes.

## Verified baseline

| Check | Result at `e5a333c` |
|---|---:|
| Full Docker regressions | 3/3 |
| API/DB/broker scenario executions | 597/597 (199 per run) |
| Controlled service defects | 8/8 detected |
| Pact Provider | 3/3 |
| Allure HTML and monitoring evidence | 3/3 |
| Core line / branch coverage | 96.4% / 88.5% |
| Framework line / branch coverage | 90.4% / 96.8% |
| Maven coordinates checked by OSV | 188; no matching advisories at check time |

Evidence: [exact baseline data](reports/verified-baseline-e5a333c.json), [GitHub Actions run 48572528862](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48572528862), [engineering verification](docs/release-verification.md).

## Current candidate scope

- Five Spring Boot services, eleven Maven modules, 34 HTTP operations, gRPC and six Kafka topics (three primary topics plus their dead-letter counterparts).
- 210 authored API/DB/broker invocations across eight categories, including new recovery and lifecycle tests. Local domain model includes 133 checks.
- Local candidate verification: all eleven Maven modules built with Checkstyle and SpotBugs; 133 domain checks, 20 runtime tests, 67 framework tests and eight domain defect experiments passed. JaCoCo core: 96.4% lines / 88.0% branches; framework: 91.0% / 96.9%.
- Full distributed acceptance of the changed candidate and the final documented independent review remain mandatory.

## Architecture

```mermaid
flowchart LR
    C[Java SDET framework] --> G[Local API gateway]
    G --> O[Order service]
    G --> I[Inventory service]
    G --> P[Payment service]
    G --> D[Delivery service]
    G --> N[Notification service]
    O -->|read-only gRPC| I
    O <--> K[(Kafka commands, events and lifecycle)]
    I <--> K
    P <--> K
    D <--> K
    K --> N
    N --> NW[Local notification acknowledgement]
    O --> OD[(Order DB)]
    I --> ID[(Inventory DB)]
    P --> PD[(Payment DB)]
    D --> DD[(Delivery DB)]
    N --> ND[(Notification DB)]
    I --> R[(Redis catalog cache)]
    P --> W[WireMock payment simulator]
```

All service mutations are intended to be transactionally coupled to outbox entries. A broker acknowledgement followed by a database failure can produce redelivery; the consumer inbox and logical business constraints prevent duplicate effects. This is at-least-once transport, not a claim of exactly-once Kafka delivery.

## Quick start

### Independently verified domain checks

Requirements: JDK 21, Bash; Python 3 and PyYAML for contract checks.

```bash
./scripts/verify-domain.sh
python -m pip install -r quality-gates/requirements.txt
python -m unittest discover -s quality-gates/tests -v
python quality-gates/contract_change_detector.py
python quality-gates/mutation_verification.py
```

The Java check compiles the real shared domain sources used by the service adapters. The mutation script creates temporary local variants, never modifies the working tree, and requires the intended assertions to fail.

### Distributed lab (verified baseline; current candidate acceptance pending)

Requirements: Java 21, Docker Engine with Compose v2, network access to Maven Central and the container registries. Target host RAM is 16 GB; measured minimum remains unknown. No cloud account or paid license is required.

```bash
./scripts/run-lab.sh smoke
./scripts/run-lab.sh standard
./scripts/run-lab.sh full
```

Windows equivalent: `powershell -ExecutionPolicy Bypass -File scripts/run-lab.ps1 -Profile standard` (the bypass applies only to this PowerShell invocation; inspect the script before using it). The runner generates local credentials, starts a **disposable OrderFlow-only lab**, executes selected tests, captures logs and tears down its own volumes. It is not a production deployment tool. Never reuse this Compose project name with an existing dataset.

Local endpoints: gateway `127.0.0.1:8080`, Grafana `127.0.0.1:13000`, Jaeger `127.0.0.1:16686`. Read-only test DB and Kafka observation are also loopback-bound. Do not expose this synthetic lab to the Internet.

## Engineering modules

- `core`: saga reducer, inventory and monetary invariants, delivery state machine, request fingerprinting, event envelope.
- `services`: five independently runnable Spring Boot applications with service-owned PostgreSQL databases, JDBC transactions, Flyway migrations, inbox and outbox.
- `contracts`: OpenAPI baseline, event JSON Schema, protobuf, Pact consumer/provider source.
- `automation-framework`: REST Assured client, data factory, scenario orchestration, bounded read-only Kafka and SQL checks, failure diagnostics and restricted lab fault controller.
- `tests`: TestNG API, E2E, contract, data, authorization, asynchronous and resilience suites; isolated PostgreSQL Testcontainers checks.
- `quality-gates`: compatibility detector, domain mutation checks, source syntax validation, fail-closed release gate.
- `monitoring`, `infrastructure`, `scripts`: Compose, WireMock, gateway, Prometheus, Grafana and run lifecycle configuration.

## Selected complex scenarios

- An approved payment whose response times out is reconciled before cancellation can proceed.
- Paid-order cancellation waits for delivery cancellation, refund confirmation and inventory release.
- A shipment/cancellation race may end in shipment or full compensation, never both.
- Duplicate requests with the same owner/key/payload return the existing order; a changed payload conflicts.
- Concurrent reservations are serialized by the inventory SKU row lock.

## Documentation

[System design](docs/system-architecture.md) · [Test design](docs/test-architecture.md) · [API](docs/api-specification.md) · [Events](docs/event-catalog.md) · [Data ownership](docs/database-model.md) · [Saga](docs/state-machine.md) · [Test strategy](docs/test-strategy.md) · [Scenario catalog](docs/test-scenario-catalog.csv) · [Requirements traceability](docs/requirements-traceability.csv) · [Reliability](docs/reliability-testing.md) · [ADR](docs/adr/) · [CI/CD](docs/ci-cd.md) · [Troubleshooting](docs/troubleshooting.md) · [Quick start](docs/quick-start.md) · [Verification](docs/release-verification.md)

Synthetic data only. This independent engineering project is not represented as a deployed commercial system or proof of years of employment. [MIT license](LICENSE).
