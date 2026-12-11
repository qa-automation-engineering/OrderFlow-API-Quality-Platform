# Release verification

[Verified CI](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48614143278) · [Results JSON](evidence/results.json) · [Scenario results](evidence/scenarios.csv) · [Dashboard](index.html)

Tested revision: `34e256f0830dfabd531586fa3ba5e1fe5c1ced03`. Verification date: 10 December 2026.

| Full run | Passed | Failed | Skipped | Duration |
|---|---:|---:|---:|---:|
| 1 | 210 | 0 | 0 | 1327 s |
| 2 | 210 | 0 | 0 | 1271 s |
| 3 | 210 | 0 | 0 | 1112 s |

All 630 distributed invocations passed. Each environment verified the five services, 29 PostgreSQL Testcontainers cases, Pact provider, Allure output, Grafana, Prometheus and Jaeger. All eight controlled service defects were detected by their designated assertions. The automated technical acceptance job passed.

Core: 134/139 lines and 213/242 branches. Automation framework: 182/200 lines and 154/159 branches. Strict build, compatibility and source configuration checks passed. The Maven SBOM contains 188 checked coordinates; the point-in-time OSV review returned no matching advisories and license metadata was present.

Resource snapshots at the end of the three runs: 2506.96 MiB, 2541.97 MiB, 2482.54 MiB. These are end-of-run observations, not peak memory or production capacity measurements.

Scope: synthetic local laboratory, not production certification. The published documentation and normalized report preserve the exact tested source revision. Original test artifacts are indexed in [EVIDENCE_INDEX.md](../EVIDENCE_INDEX.md).
