# Quick start

## Requirements

JDK 21, Docker Engine or Docker Desktop with Compose v2, Python 3, Git, and access to Maven Central and the container registries. Maven Wrapper is included. Ensure the fixed loopback ports 8080, 15432, 19092, 13000 and 16686 are available.

## Linux / macOS

From the repository root:

~~~bash
./scripts/run-lab.sh smoke
./scripts/run-lab.sh standard
./scripts/run-lab.sh full
~~~

## Windows

~~~powershell
./scripts/run-lab.ps1 -Profile smoke
./scripts/run-lab.ps1 -Profile full
~~~

Run profiles sequentially. The runner generates local credentials, creates a unique Compose project, starts the services, runs the selected tests, captures diagnostics, and tears down its own disposable volumes. Reports are written under `reports/lab-*` or the explicit output directory. The full profile includes Pact provider verification.

## Inspect the application

For a separate disposable manual session, use the repository's initialization script and Docker Compose. The API gateway listens on `http://127.0.0.1:8080`, Grafana on `http://127.0.0.1:13000`, Jaeger on `http://127.0.0.1:16686`. Credentials are generated locally in the ignored `.env` file. Do not expose these interfaces externally or reuse an existing data volume.

For fast domain checks without Docker, use `./scripts/verify-domain.sh` or `./mvnw -B -ntp -DskipITs=true clean verify`. See [API specification](api-specification.md), [troubleshooting](troubleshooting.md) and [evidence](../EVIDENCE_INDEX.md).
