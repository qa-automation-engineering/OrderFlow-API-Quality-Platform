# CI/CD and release evidence

Five workflows are present: PR validation, integration/contracts, full regression, reliability, and release gate. All external Actions are pinned to full Git commit SHAs. Docker Compose external images and Dockerfile bases are pinned to registry digests; the Maven Wrapper pins its distribution and checksum. The backend image is built from the checked-out source.

PR validation compiles and tests the project, validates contracts, runs the Python gates, Checkstyle and SpotBugs. The integration workflow exercises the real distributed lab. Before a complete suite, a separate business smoke preflight checks order progression and compensation; its evidence is never counted toward the full-suite total.

The full-regression workflow uses three sequential hosted jobs, each with a fresh checkout and its own isolated Compose project. After all three runs succeed, a separate quality job generates an exact-commit CycloneDX SBOM, checks Maven advisory and license metadata, and reviews the tracked Git history and lab configuration. All actual artifacts are retained even on failure.

The full-regression workflow also assembles an exact-commit technical-acceptance artifact after the full, defects and quality jobs have succeeded. The release workflow downloads the three full-run artifacts and the quality evidence. It derives objective reviews from the real Failsafe XML, scenario manifest, Pact provider results, resource measurements, monitoring evidence and generated Allure HTML. The release gate checks the exact revision, category minimums, coverage, unique invocation identities and SHA-256 digests of the evidence files.

After three successful full runs, the workflow executes eight fixed business-defect variants in separate disposable lab worktrees. Only a failure of the designated business assertion is accepted as detection; startup, transport, configuration and skipped-test failures are rejected. The release gate checks those actual artifacts and their hashes. The final documented engineering review remains separate; its absence blocks release. A clean hosted checkout is a reproducibility check, not an independent human review. The workflows do not publish or tag a release automatically.

See [release verification](release-verification.md) for actual executed results and outstanding criteria.
