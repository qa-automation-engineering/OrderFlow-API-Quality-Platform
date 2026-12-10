# Release verification report — development checkpoint

Date: 2026-12-10. Target release: 1.0.0. Source version: 0.1.0-SNAPSHOT. Decision: **BLOCKED** pending complete distributed acceptance.

## Executed on Windows 10, JDK 21, Maven 3.9.16

- The latest clean dependency-resolved `mvn clean verify -DskipITs=true` succeeded for all eleven child modules and the parent. Five executable Spring Boot applications were produced. Integration test sources compiled; this is not an integration execution.
- Domain suite: 129 checks per clean execution; three earlier independent clean runs succeeded. Reachable model: 30 states, 44 accepted and 406 rejected transitions. Eight controlled domain mutants were detected by their intended assertions. These are domain experiments, not full service-level defect verification.
- Pact consumer test passed. The gRPC Netty transport regression passed on a real loopback socket with the generated client and server. gRPC runtime libraries in both affected executable JARs were verified to be aligned at 1.84.1.
- Automation framework: 65/65 tests passed, including an actual REST Assured HTTP GET/POST regression on a loopback socket, JDBC mapping on a disposable in-memory database, simulated broker observations, failure-controller lifecycle and diagnostic behavior.
- JaCoCo: core 132/137 lines (96.4%) and 208/235 branches (88.5%); automation-framework 170/188 lines (90.4%) and 149/154 branches (96.8%). Both modules exceed the 80% line and 70% branch thresholds.
- Python gate tests: 46/46 passed. OpenAPI compatibility detector: zero breaking changes against the existing baseline. Static configuration validation and Java syntax parsing succeeded.
- API inventory: 32 HTTP operations, including gateway health. Scenario inventory: 199 authored and compiled invocations across eight categories. The first complete full-profile execution recorded 195 passes and four failures; see the exact-run evidence below.

## Actual distributed CI history

- GitHub Actions run 48547924718: inventory startup failed because an older grpc-netty-shaded runtime was mixed with the Spring Boot-managed gRPC core. The dependency versions were aligned and a real socket-level regression test was added.
- GitHub Actions run 48553003521, commit cde5985afe39db618af1f87c409d7db981ccb743: all five services, infrastructure and gateway started successfully; 25 database/transport integration cases passed, but the REST Assured client failed before sending requests because Groovy 5 was incompatible with the selected REST Assured 5.5.6. Failsafe reported five configuration failures and 88 skipped cases. The Groovy version is now aligned with REST Assured's supported major version, and the real HTTP transport regression passes.
- GitHub Actions run 48556326381, commit c59adaecc526b1579b09a6b9d2a775a476c426de: the stack started, but the Kafka producer rejected delivery timeout shorter than the effective request timeout plus linger. The transactional outbox did not publish order commands, and Failsafe reported 22 failures, 159 skips and 29 other test/configuration records out of 210. Fixed all five producer configurations and verified five managed-client construction tests locally. Added a separate real business smoke preflight to stop before the full suite if order progression is broken. These changes still require broker-backed verification.
- GitHub Actions run [48565111913](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48565111913), commit `947bd6c50f97cf75763caf480c4324803079340a`: preflight passed; full scenario manifest records 195 passed, 4 failed, 0 skipped of 199. All five backend applications, Kafka, PostgreSQL, Redis and the gateway were exercised. Allure HTML and observability artifacts were produced; Pact provider stage did not run after the failing full suite. Three contract errors lacked an explicit problem type and the Redis outage exceeded the HTTP deadline.
- The four failures were addressed by explicit RFC 9457 problem type URIs, one-second Redis connect/command deadlines, and no repeated cache request after a failed read. A targeted strict Maven build passed, including three actual MVC response tests, five H2-backed cache fallback tests and five Kafka configuration tests. The R02 distributed scenario now enforces a five-second fallback deadline.
- Strict full local Maven verification of `947bd6c` passed. The CycloneDX/OSV check returned no matching advisories for 188 exact Maven dependencies, all with license metadata. This is scoped point-in-time evidence, not a guarantee of security.
- The release automation now verifies evidence from three clean hosted checkouts, hashes the reviewed artifacts, and verifies declared image digests, action pins and repository-local lab configuration. 39 Python gate tests passed locally.
- The next full distributed run must validate the current code, not reuse the previous run's partial evidence.

## Verified distributed baseline

GitHub Actions [48572528862](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48572528862), exact clean commit `e5a333cdf69ea9879499b7caf34b3dcbbd92059d`: three full profiles passed, each 199/199 invocations, zero failures/skips. All three Pact provider runs, Allure reports, Prometheus targets, Grafana and five Jaeger services were observed. Eight controlled service defects were detected by their designated assertions; all mutant environments were torn down. Exact SBOM contained 188 public Maven coordinates; OSV returned no matches and all had license metadata at check time. Source configuration review passed.

End-of-run Docker memory snapshots: 2227.5, 2343.2 and 2249.7 MiB; elapsed run durations: 868, 972 and 930 seconds. These are not peak-resource or load-test claims. See `reports/verified-baseline-e5a333c.json`.

Reassembling the archived evidence found an empty optional successful initialization log that the outer gate rejected. The candidate now preserves and hashes such optional logs but includes only nonempty substantive evidence; required logs remain mandatory. Independent final review was absent. The baseline was not declared a stable release.

## Current candidate additions

Separate committed CREATED and RESERVED states, internal lifecycle contract and topic, per-service DLT recovery ledger, bounded worker attempts, quarantine, explicit OPS retry, and local notification acknowledgements. Source inventory is 210 distributed scenarios, 34 HTTP operations and 133 domain checks. The local strict Maven build passed all eleven modules; 133/133 domain checks, 20/20 runtime tests, 67/67 framework tests, 8/8 domain mutants and the 46 Python checks passed. Candidate JaCoCo: core 96.4% lines and 88.0% branches; framework 91.0% lines and 96.9% branches. The archived eight service-defect results were revalidated with the corrected optional-log handling. Current-revision distributed acceptance must still be generated.

## Open acceptance requirements

Three successful full-profile runs on the same clean Git revision, full service defect verification, Pact provider verification, resource measurements, dependency and code review, clean-clone execution, observed monitoring/Allure results and release review remain mandatory. The new lifecycle and DLT code must pass its exact-revision tests and review. A human independent review is not fabricated. The local laptop does not have Docker enabled; distributed runs use the repository's isolated GitHub Actions environment.

No stable release is claimed. The repository is private during acceptance. All data and credentials used by the lab are synthetic and local. The project is not represented as a real commercial deployment or evidence of years of employment.
