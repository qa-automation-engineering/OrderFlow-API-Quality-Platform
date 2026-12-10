# CI/CD

Five workflows are present: PR validation, integration/contracts, full regression, reliability, and release gate. They use read-only repository permissions and do not publish automatically. The three-run workflow is serialized, each job starts a separate clean environment, and artifacts are retained even on failure. The runner captures real Failsafe XML, scenario category evidence and Allure input data; no report is fabricated.

The release workflow downloads the full-run artifacts and fails closed if any mandatory evidence is missing. Other evidence, including service defect checks, dependency review and measured JaCoCo coverage, is not yet complete. GitHub Actions has not run because no repository has been published. Action references and container tags require digest/commit pinning review before a stable release.
