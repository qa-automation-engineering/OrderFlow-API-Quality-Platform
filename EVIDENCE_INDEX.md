# Verification evidence

Tested revision: [`34e256f0830dfabd531586fa3ba5e1fe5c1ced03`](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/commit/34e256f0830dfabd531586fa3ba5e1fe5c1ced03). [GitHub Actions full regression](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48614143278) completed on 10 December 2026.

| Evidence | Result / location |
|---|---|
| Full profiles | 210/210 in each of three clean hosted environments |
| Normalized results | [results.json](docs/evidence/results.json) |
| Scenario-level outcomes | [scenarios.csv](docs/evidence/scenarios.csv) |
| Report | [Verification dashboard](https://qa-automation-engineering.github.io/OrderFlow-API-Quality-Platform/) · [offline HTML](docs/index.html) |
| Allure, JaCoCo, original test reports | `full-run-1`, `full-run-2`, `full-run-3` artifacts on the linked CI run |
| Service defect verification | Eight `service-defect-*` artifacts; all detected |
| SBOM and static checks | `release-quality` artifact |
| Exact-revision acceptance | `technical-acceptance` artifact; PASS |

The public report includes normalized executed outcomes and provenance, not raw authenticated request logs. Original CI artifacts may be subject to retention and GitHub sign-in requirements. The release includes the source archive and compact offline evidence package.
