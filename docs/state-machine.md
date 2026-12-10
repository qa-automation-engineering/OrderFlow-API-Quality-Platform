# Order saga and cancellation semantics

`OrderSaga.apply(State, Event)` returns the next state and immutable command list. It has no network or database dependencies. The reachable-state checker explores every enum event at every reachable state and asserts business invariants.

| Input / condition | State or effect |
|---|---|
| Create request | CREATED; persist history, publish status, enqueue START |
| START from CREATED | RESERVATION_PENDING; reserve |
| RESERVED | RESERVED; enqueue internal BEGIN_PAYMENT |
| BEGIN_PAYMENT from RESERVED | PAYMENT_PENDING; capture |
| Reservation rejected | FAILED, or CANCELLED if a cancellation was requested |
| PAYMENT_UNCERTAIN | PAYMENT_UNCERTAIN or CANCELLATION_PENDING; reconcile |
| PAYMENT_CAPTURED | PAID; create delivery, or refund if cancellation already requested |
| PAYMENT_DECLINED | CANCELLATION_PENDING; release reserved inventory |
| DELIVERY_READY | FULFILLING or cancellation pending |
| DELIVERY_SHIPPED | SHIPPED; commit reservation |
| DELIVERY_DELIVERED | DELIVERED; late commit confirmation allowed |
| CANCEL_REQUESTED | Wait for in-flight operations, cancel delivery before refund |
| DELIVERY_CANCELLED | Refund confirmed payment |
| DELIVERY_CANCEL_REJECTED | Shipment wins; no refund |
| PAYMENT_REFUNDED | Release inventory |
| RESERVATION_RELEASED | CANCELLED or FAILED according to reason |

Other transitions throw `InvalidTransition`. A final cancelled/failed state cannot have a held reservation, unresolved payment or active delivery. A shipped order requires captured payment. An informational cancellation rejection after shipment does not issue another commit command.

CREATED is returned by the first committed create transaction. RESERVED is a separate committed transition with its own history version and status event. START and BEGIN_PAYMENT are delivered on the internal lifecycle topic, and their deterministic identities are checked against the order and reservation history. A late internal trigger after cancellation is consumed without reopening the order. The new states are covered by D21, K21 and R19; their distributed acceptance belongs to the new revision.
