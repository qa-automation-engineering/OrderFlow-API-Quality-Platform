# System architecture

The order aggregate owns workflow status and never updates foreign databases. Inventory owns a stock row and reservation records; payment owns its ledger; delivery owns physical dispatch status; notification consumes confirmed order status events. The gateway is a local HTTP reverse proxy. The inventory query is an internal gRPC read operation, not a reservation decision. Redis caches immutable catalog names; live stock comes from PostgreSQL.

A transaction includes the service's local business mutation, its inbox receipt where applicable, and outgoing messages. The outbox relay sends committed rows to Kafka with `orderId` as partition key, then records acknowledgement. A relay crash can repeat a message. The receiver inserts the event ID into a unique inbox before mutating business state, in the same transaction. Logical constraints provide a second line of defense. A PostgreSQL advisory lock serializes relay workers per database. This trades throughput for a simpler per-aggregate sequencing proof in the lab.

Kafka commands, public events and internal lifecycle triggers use separate primary topics with three partitions each; each has its own DLT. Ordering is only guaranteed within a topic partition. An exhausted record is stored in the owning database before the DLT mirror is acknowledged. A bounded recovery worker retries the exact stored envelope through the normal transactional handler. The local notification sink acknowledges synthetic deliveries; failed acknowledgements roll back the inbox. See the recovery runbook for quarantine and operator retry.

The payment simulator uses deterministic synthetic amounts: 13 minor units is declined, 17 causes a delayed capture response and a successful reconciliation, other valid amounts are approved. This is intentionally a mock of an external dependency, not a real payment processor.

The source uses Spring Boot 4.1.3, a published stable version (https://spring.io/blog/2026/11/20/spring-boot-4-1-3-available-now/). External dependency resolution and startup passed in the verified baseline. See the exact-revision verification report for the current candidate.
