# ADR-004: Local synthetic lab

Decision: loopback-only gateway and synthetic WireMock payment provider; no real external payment operations or corporate data. Rejected: dependency on a paid external test platform or production system. Consequence: tests are reproducible without cloud credentials, but local security and simulated provider outcomes are not evidence of production hardening. Three clean Docker regressions and resource snapshots are documented in the verification report.
