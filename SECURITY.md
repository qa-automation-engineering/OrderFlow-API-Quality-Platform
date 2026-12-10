# Security scope

OrderFlow is a synthetic local testing laboratory, not an Internet-facing production platform. Basic authentication is suitable only for this loopback-bound demonstration; external deployment requires a separately reviewed TLS, identity and network model. Credentials are generated locally and must never be committed. Do not expose database, Kafka, WireMock, Grafana or tracing ports publicly.

Only use the provided fault controller with the repository's own isolated Compose lab. Recovery endpoints accept OPS-authenticated requests on fixed local service routes, and only requeue previously recorded eligible messages. They do not accept new payloads or arbitrary broker topics. Automatic retry and manual requeue counts are bounded; invalid envelopes remain quarantined. Report any suspected security defect through the repository owner's chosen private channel; no support SLA is claimed.

External Actions and container bases are pinned to immutable revisions/digests. The release workflow collects the exact Maven SBOM, advisory and license inventory, and a defensive review of tracked history and the local container configuration. Such checks are bounded and do not establish that the project or third-party components are free of vulnerabilities. Final acceptance requires the review evidence for the exact release commit.
