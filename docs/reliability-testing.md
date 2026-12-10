# Reliability tests

The fault controller restricts operations to the repository's own isolated Compose services. Every controlled stop is paired with restart in a finally block. The test runner tears down its own project and captures evidence.

The verified baseline passed all 15 resilience invocations in each of three full runs. Temporary payment-service and Kafka outages, Redis fallback, restarts, cancellation compensation and delivery consistency were verified.

The new candidate adds R16–R19: provider reconciliation after exhausted broker retries, synthetic notification retry, quarantine and explicit operator recovery, and cancellation of a committed CREATED order before its queued START. The source now contains 19 resilience invocations. See [recovery runbook](recovery-runbook.md) for precise behavior and evidence requirements. These additions require full execution on the new revision.
