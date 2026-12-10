# OrderFlow — Backend API Quality Platform

A Java 21 engineering repository for testing the correctness of a synthetic distributed order-processing system. The central engineering concern is not HTTP status coverage, but preservation of business invariants across asynchronous service boundaries, retries, uncertain payment outcomes and compensation.

**Development status: 0.1.0-SNAPSHOT — release blocked.** The dependency-free Java domain suite has actually been compiled and executed. All eleven Maven modules and five executable Spring Boot JARs have now built successfully with Java 21; the distributed Docker environment has started successfully in CI, but full-profile acceptance is pending. Do not interpret the source inventory or workflow definitions as completed service test runs. See [verification](docs/release-verification.md) and [release gate](reports/release-gate.txt).

## Verified results

| Check | Result |
|---|---|
| Java 21 domain suite | 129/129, three separate clean compilations and executions |
| Reachable saga states | 30, with 44 accepted and 406 rejected transitions inspected |
| Contract detector and release gate tests | 24/24 |
| Maven verification (integration tests excluded) | 11 modules, five executable JARs, BUILD SUCCESS |
| Core line / branch coverage | 96.4% / 88.5% |
| Framework line / branch coverage | 90.4% / 96.8%; meets target |
| Controlled domain mutants | 8/8 detected; full service defect verification pending |
| API/DB/broker scenario source inventory | 199 authored and compiled; not executed on the full stack |
| Full Docker regressions | 0/3 |
| HTTP API operations | 32 |
| Framework unit and transport suite | 65/65 |
| gRPC transport regression | Passed |
| Release acceptance | BLOCKED |

Evidence: [domain XML](reports/domain-tests.xml), [clean runs](reports/domain-runs/), [mutation results](reports/domain-mutation-results.json), [contract tests](reports/contract-unit-run.log), [static checks](reports/static-verification.txt).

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
    O <--> K[(Kafka commands and events)]
    I <--> K
    P <--> K
    D <--> K
    K --> N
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

### Distributed lab (configuration supplied, execution not yet verified)

Requirements: Java 21, Maven 3.9+, Docker Engine with Compose v2, network access to Maven Central and the container registries. Target host RAM is 16 GB; measured minimum remains unknown. No cloud account or paid license is required.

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
