# Event catalog

`contracts/event-types.json` defines current command and event names; `contracts/event-envelope.schema.json` defines the versioned envelope. The baseline is under `contracts/baseline/`. The `id`, `orderId`, `correlationId`, type, SKU, quantity, amount and schema version are carried in every envelope. A derived event ID is deterministic for the causal parent and type.

| Topic | Purpose |
|---|---|
| orderflow.commands.v1 | Order saga commands consumed by owning services |
| orderflow.events.v1 | Business confirmations and order status notifications |
| orderflow.commands.v1.DLT | Exhausted command handling |
| orderflow.events.v1.DLT | Exhausted event handling |

Partition key: order UUID. Event listeners ignore unrelated event types. Relevant messages are deduplicated transactionally. DLT handling is configured but untested; replay/runbook completion and full schema enforcement are release work. Four topics are currently defined, below the original approximate 8–12 target; the architecture favors typed events over unnecessary topic proliferation.
