#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f .env ]]; then echo '.env already exists; not overwriting'; exit 0; fi
umask 077
for k in POSTGRES_PASSWORD DB_ORDER_PASSWORD DB_INVENTORY_PASSWORD DB_PAYMENT_PASSWORD DB_DELIVERY_PASSWORD DB_NOTIFICATION_PASSWORD DB_READER_PASSWORD ALICE_PASSWORD BOB_PASSWORD OPS_PASSWORD GRAFANA_PASSWORD; do
  printf '%s=%s\n' "$k" "$(openssl rand -hex 24)"
done > .env
