# Release verification report — development checkpoint

Date: 2026-12-10. Target release: 1.0.0. Source version: 0.1.0-SNAPSHOT. Decision: **BLOCKED**.

## Executed on a Windows 10 laptop, JDK 21, Maven 3.9.16

- Dependency resolution succeeded. Three dependency-resolved Maven verification builds succeeded, including the latest `clean verify -DskipITs=true` after adding the stricter evidence listener. All eleven child modules and the parent built; five executable Spring Boot JARs were generated.
- Domain suite: 129 checks in each of three independent clean compilations and executions. Reachable model: 30 states, 44 accepted and 406 rejected transitions. Eight controlled domain mutants were detected by their intended assertions. These are domain experiments, not service-level defect verification.
- Pact consumer test: passed. Provider verification against the full stack is not executed.
- Automation framework unit suite: 9 passed. The Python contract detector and release gate suite: 24 passed (14 compatibility, 10 release evidence gate tests).
- Bash and PowerShell lab script syntax checked.
- Measured JaCoCo coverage from the latest Maven run: core 132/137 lines (96.4%), 208/235 branches (88.5%); automation-framework 12/100 lines (12.0%), 10/108 branches (9.3%). Framework coverage is below the acceptance thresholds.
- Source catalog: 183 authored and compiled API/DB/broker test invocations in 161 methods. Full-stack executions: 0/3. No integration test passes are claimed.

See `reports/build-checkpoint/` for the build summary and actual JaCoCo XML. Prior domain reports are retained as historical evidence.

## Open acceptance requirements

Docker is absent and WSL/Virtual Machine Platform are disabled on the laptop. The connected session does not have administrator privileges. No OS security or boot settings were changed. The Docker-based service stack, provider contract verification, Testcontainers, Allure integration report, monitoring and resource measurements remain unverified.

All eight scenario category minimums are now met in authored source, but must be demonstrated by actual full-stack execution. The current REST interface has 18 operations, below the 30–45 target. The framework coverage gate is not met. Full service-level mutation tests, dependency review, clean-clone execution, diagnostic completeness, durable reconciliation/DLT remediation, retry coverage, independent review and official Maven Wrapper remain outstanding.

The repository is for synthetic local testing only. A dedicated private GitHub repository was created for staging, rather than publishing an unaccepted release. No other repository was modified. Do not treat this development checkpoint as a stable release or evidence of years of employment.

`reports/release-gate.txt` records the blocked release decision. A release must have complete, same-commit evidence and independent clean runs.
