# Reliability tests

The fault controller restricts operations to the repository's own known Compose services. Tests stop payment, Redis or Kafka and restore them in `finally`; delivery is restarted and its persisted state is checked. These are local synthetic failures. No third-party service or public host is targeted. The tests must run sequentially in a disposable lab, with teardown and logs captured.

A temporary payment outage should leave the saga pending, not create a terminal failure. A Kafka outage should leave the command in the committed outbox. Redis failure should affect the catalog cache only. Delivery restart should preserve the database state. None of these distributed tests have run yet. Reconciliation exhaustion and DLT remediation require additional work before full acceptance.
