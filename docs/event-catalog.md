# Event catalog

The public command/event contract is unchanged from the baseline: `contracts/event-envelope.schema.json`. Internal order lifecycle triggers use a separate schema `contracts/lifecycle-envelope.schema.json`. `contracts/event-types.json` lists the exact types by primary topic. The envelope contains the stable ID, order/correlation IDs, type, SKU, quantity, amount and schema version.

| Topic | Purpose |
|---|---|
| orderflow.commands.v1 | Business commands for owning services |
| orderflow.events.v1 | Confirmations and order-status notifications |
| orderflow.lifecycle.v1 | Internal START and BEGIN_PAYMENT triggers |
| orderflow.commands.v1.DLT | Exhausted command processing |
| orderflow.events.v1.DLT | Exhausted event processing |
| orderflow.lifecycle.v1.DLT | Exhausted internal lifecycle processing |

All topics have three partitions, keyed by order UUID. Ordering is guaranteed only within a topic partition. Public lifecycle statuses are emitted before the next causal step, without changing the existing public event enum. Each service maintains its own durable recovery ledger for exhausted records. See [recovery runbook](recovery-runbook.md).
