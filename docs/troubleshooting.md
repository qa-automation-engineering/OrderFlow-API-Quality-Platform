# Troubleshooting

- Domain verification: check `java -version` and `javac -version`; both must report 21. Inspect the generated JUnit XML for the failing invariant.
- Maven: ensure Java 21 is selected, the repository can resolve external dependencies and the reactor includes all module POMs. Do not downgrade Java or change dependencies just to suppress a failure.
- Docker: verify the engine, Compose version, memory, disk and required loopback ports. Inspect `compose-setup.log`, `compose.log`, `compose-ps.txt` and container metrics.
- Credential initialization: preserve the generated `.env` while a volume exists; changing it independently of PostgreSQL initialization can cause authentication failures. Use only a disposable lab.
- Kafka: inspect the topic creation job, listener configuration, DLTs and outbox pending rows. Do not retry commands manually without understanding idempotency and compensation.
- Failed release gate: inspect every BLOCK entry. Missing evidence is a real failure to meet acceptance, not an instruction to fabricate a report.
