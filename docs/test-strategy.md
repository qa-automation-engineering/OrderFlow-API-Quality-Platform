# Test strategy

The priority is business-risk coverage: duplicate monetary effects, negative stock, ownership boundaries, incompatible contracts, partial failure and concurrent cancellation/shipment. Domain rules run first. API and integration testing require the complete lab. Testcontainers checks SQL constraints in a disposable database; Pact consumer/provider sources target the seeded catalog contract.

Current inventory, not executed results: functional 58/45, integration 30/30, contract 25/25, E2E 20/20, asynchronous 20/20, data 20/15, resilience 15/15, authorization 11/10. Total 199/180 minimum; all category minima are present in compiled source. Full CI run 48565111913 recorded 195 passed, 4 failed and no skipped invocations; the corrected revision requires a new successful run. Eight domain mutants are deliberately isolated and do not satisfy the full-service defect acceptance requirement.

Pass criteria: three successful full clean runs, no skipped/failed tests, 80% line and 70% branch measured coverage, all required service defect variants detected, dependency and secret review, clean-clone verification and release review. Release evidence is currently missing; no green status is claimed.
