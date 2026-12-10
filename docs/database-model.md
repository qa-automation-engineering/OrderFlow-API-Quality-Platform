# Database ownership

One local PostgreSQL instance hosts five independent service databases. Each application has a distinct login and owns only its database. The test role in each database receives SELECT by default for application-created tables; the integration test harness never uses the application owner. Database creation is performed during disposable volume initialization. Flyway applies service-specific schema migrations.

| Database | Business tables |
|---|---|
| order_db | orders, order_history |
| inventory_db | stock, reservations |
| payment_db | payments, payment_history |
| delivery_db | deliveries, delivery_history |
| notification_db | notifications |

All databases also contain inbox, outbox and a service-owned dead_letter_recovery ledger. The ledger uniquely identifies original topic/partition/offset, keeps a bounded automatic attempt count, records explicit operator requeues and retains quarantined records. Unique constraints cover message IDs and logical operation keys. Stock reservations and delivery state updates serialize with row locks. Monetary values and quantities are checked in both domain logic and relevant database constraints. Cross-database transactional queries are not used in the application. The test harness checks each database separately.

The baseline passed 25 PostgreSQL Testcontainers scenarios in each full run. Four additional recovery-ledger constraint scenarios use the real migrations in the candidate; current-revision execution is required.
