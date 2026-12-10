# ADR-001: Service-owned data

Decision: five databases and independent application roles in one local PostgreSQL instance. Rejected: shared writable schema (breaks ownership and hides integration risk), five database containers (higher lab resource overhead). Consequence: cross-service business consistency must be observed through events and read-only testing, not cross-database writes. Acceptance depends on real privilege and migration tests.
