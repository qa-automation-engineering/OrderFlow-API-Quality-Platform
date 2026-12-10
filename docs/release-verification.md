# Release verification report — development checkpoint

Date: 2026-12-10. Target release: 1.0.0. Source version: 0.1.0-SNAPSHOT. Decision: **BLOCKED** pending complete distributed acceptance.

## Executed on Windows 10, JDK 21, Maven 3.9.16

- The latest clean dependency-resolved `mvn clean verify -DskipITs=true` succeeded for all eleven child modules and the parent. Five executable Spring Boot applications were produced. Integration test sources compiled; this is not an integration execution.
- Domain suite: 129 checks per clean execution; three earlier independent clean runs succeeded. Reachable model: 30 states, 44 accepted and 406 rejected transitions. Eight controlled domain mutants were detected by their intended assertions. These are domain experiments, not full service-level defect verification.
- Pact consumer test passed. The gRPC Netty transport regression passed on a real loopback socket with the generated client and server. gRPC runtime libraries in both affected executable JARs were verified to be aligned at 1.84.1.
- Automation framework: 65/65 tests passed, including an actual REST Assured HTTP GET/POST regression on a loopback socket, JDBC mapping on a disposable in-memory database, simulated broker observations, failure-controller lifecycle and diagnostic behavior.
- JaCoCo: core 132/137 lines (96.4%) and 208/235 branches (88.5%); automation-framework 170/188 lines (90.4%) and 149/154 branches (96.8%). Both modules exceed the 80% line and 70% branch thresholds.
- Python gate tests: 24/24 passed. OpenAPI compatibility detector: zero breaking changes against the existing baseline. Static configuration validation and Java syntax parsing succeeded.
- API inventory: 32 HTTP operations, including gateway health. Scenario inventory: 199 authored and compiled invocations across eight categories. None of the latest full-profile scenarios is yet counted as a pass.

## Actual distributed CI history

- GitHub Actions run 48547924718: inventory startup failed because an older grpc-netty-shaded runtime was mixed with the Spring Boot-managed gRPC core. The dependency versions were aligned and a real socket-level regression test was added.
- GitHub Actions run 48553003521, commit cde5985afe39db618af1f87c409d7db981ccb743: all five services, infrastructure and gateway started successfully; 25 database/transport integration cases passed, but the REST Assured client failed before sending requests because Groovy 5 was incompatible with the selected REST Assured 5.5.6. Failsafe reported five configuration failures and 88 skipped cases. The Groovy version is now aligned with REST Assured's supported major version, and the real HTTP transport regression passes.
- GitHub Actions run 48556326381, commit c59adaecc526b1579b09a6b9d2a775a476c426de: the stack started, but the Kafka producer rejected delivery timeout shorter than the effective request timeout plus linger. The transactional outbox did not publish order commands, and Failsafe reported 22 failures, 159 skips and 29 other test/configuration records out of 210. Fixed all five producer configurations and verified five managed-client construction tests locally. Added a separate real business smoke preflight to stop before the full suite if order progression is broken. These changes still require broker-backed verification.
- The next full distributed run must validate the current code, not reuse the previous run's partial evidence.

## Open acceptance requirements

Three successful full-profile runs on the same clean Git revision, full service defect verification, Pact provider verification, resource measurements, dependency and code review, clean-clone execution, observed monitoring/Allure results and release review remain mandatory. Further service lifecycle and retry/DLT diagnostic completeness must be reviewed against the original requirements. The local laptop does not have Docker enabled; distributed runs use the repository's isolated GitHub Actions environment.

No stable release is claimed. The repository is private during acceptance. All data and credentials used by the lab are synthetic and local. The project is not represented as a real commercial deployment or evidence of years of employment.
