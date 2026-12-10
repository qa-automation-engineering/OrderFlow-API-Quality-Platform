# ADR-002: At-least-once delivery with transactional inbox/outbox

Decision: store outgoing messages with the business mutation, publish after commit and mark after broker acknowledgement. Consumer deduplication is in the same local transaction as the business effect. Rejected: pretending Kafka delivery is globally exactly once, or updating the DB and broker without a durable handoff. Consequence: relay duplicates are expected; stable IDs and unique business constraints are required. Pending: crash-window integration proof and DLT remediation.
