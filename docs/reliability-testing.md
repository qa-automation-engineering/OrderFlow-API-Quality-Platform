# Reliability testing

Nineteen resilience scenarios per full run verify service outages, Redis fallback, Kafka outbox recovery, persisted state after restarts, cancellation compensation, reconciliation after exhausted broker retries, notification-provider recovery, quarantine, explicit operator retry and cancellation before the queued START.

The fault controller is restricted to the repository's isolated local Compose environment. Controlled stops are paired with restart in a finally block. The test runner collects diagnostics and tears down its own project. All nineteen resilience cases passed in each of three clean full runs.

[Recovery runbook](recovery-runbook.md) · [Verification](release-verification.md).
