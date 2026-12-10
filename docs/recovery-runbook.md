# Dead-letter recovery runbook

Scope: the disposable OrderFlow Compose laboratory only. Do not expose the gateway or provider interfaces outside loopback. No external email, SMS or financial transaction is performed.

## Failure lifecycle

1. The normal consumer handles an event transactionally with its inbox receipt and business mutation. Failure rolls back the transaction.
2. Kafka performs three retries after the original attempt. On exhaustion, the owning service commits a recovery record keyed by original topic, partition and offset, then mirrors the record to the corresponding DLT. The original delivery is acknowledged only after the recoverer succeeds.
3. Supported, valid business envelopes enter PENDING. Invalid envelopes or wrong topic/key/type are quarantined and are never eligible for replay.
4. A worker claims one due row under a database lease, increments the automatic attempt count and reuses the original payload and event ID. The normal business handler and RECOVERED update commit together. The original inbox prevents duplicate business effects.
5. The automatic budget is five attempts, with bounded backoff. Expired claims are recovered or quarantined when the budget is exhausted. An exhausted valid record remains QUARANTINED; it is not retried indefinitely.

## Operator recovery

Use only the authenticated OPS identity of the isolated lab. List recovery records for the affected order with the documented GET recovery operation. Confirm the service, original event ID, status, failure category and attempt count. Restore the actual dependency or correct the underlying defect before retrying.

The POST recovery retry operation accepts only a positive identifier of an existing eligible quarantined record. Invalid records, active/recovered records and records that have used three manual requeues are rejected. The request does not accept a replacement payload or arbitrary topic. An explicit requeue resets the automatic budget and increments the durable operator-requeue counter.

Confirm the row becomes RECOVERED and independently check the business outcome, ledger, inventory and notification identity. Escalate unresolved or invalid records; do not bypass the eligibility checks or directly edit business state. Malformed records without an order ID remain available in the service database for authorized offline diagnosis; no automatic recovery is allowed.

## Evidence

- R16: payment-provider outage exhausts broker retries; recovery is confirmed by the actual DLT and service ledger; one logical capture is retained.
- R17: synthetic notification-provider outage; order progression is independent, a real DLT record appears, the notification recovers without duplicate projections.
- R18: five recovery attempts exhaust, record quarantines, dependency restored, explicit OPS requeue succeeds; duplicate requeue rejected.
- A12: recovery operations require OPS identity.
- I27–I30: PostgreSQL enforces source-coordinate uniqueness, quarantine eligibility and retry/requeue bounds.
- Runtime unit tests cover supported envelope routing, bounded backoff and transaction completion/rollback.

The DLT is an at-least-once diagnostic mirror; a crash between its acknowledgement and offset commit can duplicate the audit record. The service-owned recovery ledger and inbox provide logical deduplication. No exactly-once external delivery is claimed.
