# Quick start

Run `scripts/verify-domain.sh` with JDK 21 first. It compiles the shared domain code from source and writes a real XML result. Run the Python compatibility tests and mutation verification next. These checks do not require Docker or Maven.

The full lab requires Java 21, Maven, Docker Compose, registry and Maven Central access. Inspect the runner before execution; it deletes **its own disposable lab volumes** and never targets production data. Linux: `scripts/run-lab.sh smoke`, then standard and full. Windows: `scripts/run-lab.ps1 -Profile standard`. Do not use a different project with the same Compose project name.

The supplied configuration is not yet validated end-to-end. Use `reports/` and the release gate to distinguish executed evidence from intended behavior. The official Maven Wrapper has not yet been generated; use installed Maven until it is added and verified. Do not advertise one-command deployment as proven before a clean-clone test passes.
