# ADR-003: Explicit saga reducer

Decision: pure domain state machine with reservation, payment and delivery sub-states. Cancel waits for unresolved payment and delivery; refund occurs only after delivery cancellation. Rejected: independent status setters and premature final cancellation. Consequence: deterministic model-based tests are possible. Separate externally observable RESERVED is not yet implemented and remains an acceptance gap.
