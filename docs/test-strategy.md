# Test strategy

The primary risks are duplicate monetary effects, negative stock, ownership boundaries, incompatible contracts, partial failures, explicit lifecycle transitions, bounded recovery and cancellation/shipment races.

| Category | Executed cases per full run |
|---|---:|
| async | 21 |
| auth | 12 |
| contract | 25 |
| data | 21 |
| e2e | 20 |
| functional | 58 |
| integration | 34 |
| resilience | 19 |

Three independent full-profile runs passed all 210 invocations with no skips. Unit/domain checks are counted separately. Controlled service variants verify that designated business assertions detect eight independent defects. No automatic test retries are used to hide failures.

[Scenario catalog](test-scenario-catalog.csv) · [Executed results](evidence/scenarios.csv) · [Verification](release-verification.md).
