# API specification

The authoritative working specification is `contracts/openapi.yaml`: 18 HTTP operations including gateway health. `contracts/baseline/openapi-v0.1.yaml` is the compatibility baseline. `contracts/grpc/src/main/proto/inventory.proto` defines the internal `GetStock` RPC. The customer owns orders and reads stock/catalog; ops reads internal projections and advances deliveries. Credentials are local synthetic identities. Order lookups by the wrong customer return 404 rather than exposing the existence of the order.

`Idempotency-Key` scopes the operation by authenticated owner; replay with the same fingerprint returns the existing order, while a different payload yields conflict. The correlation UUID is accepted through the gateway or generated and returned. Monetary values are integer minor units. Query results and error shapes must be checked against the actual running provider before the contract can be frozen for release.

The target of 30–45 API operations is not yet reached; this document does not claim complete API coverage.
