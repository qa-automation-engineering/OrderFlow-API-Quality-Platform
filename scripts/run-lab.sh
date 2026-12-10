#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
command -v docker >/dev/null || { echo 'Docker is required for the distributed lab' >&2; exit 1; }
command -v mvn >/dev/null || { echo 'Maven is required' >&2; exit 1; }
profile=${1:-standard}
case "$profile" in
 smoke) groups=smoke;;
 standard) groups=functional,integration,contract,auth;;
 full) groups=functional,integration,contract,e2e,async,data,resilience,auth;;
 reliability) groups=resilience;;
 *) echo 'Usage: scripts/run-lab.sh smoke|standard|full|reliability [report-directory]' >&2; exit 2;;
esac
out=${2:-reports/lab-$profile};mkdir -p "$out";out=$(realpath "$out")
./scripts/init-env.sh
# Parse only generated hex credential values, not executable shell code.
while IFS='=' read -r key value; do
  case "$key" in POSTGRES_PASSWORD|DB_ORDER_PASSWORD|DB_INVENTORY_PASSWORD|DB_PAYMENT_PASSWORD|DB_DELIVERY_PASSWORD|DB_NOTIFICATION_PASSWORD|DB_READER_PASSWORD|ALICE_PASSWORD|BOB_PASSWORD|OPS_PASSWORD|GRAFANA_PASSWORD)
    [[ "$value" =~ ^[0-9a-f]{48}$ ]] || { echo "Invalid generated credential for $key" >&2; exit 2; }; export "$key=$value";; esac
done < .env
cleanup(){
  status=$?;trap - EXIT
  docker compose ps > "$out/compose-ps.txt" 2>&1 || true
  docker compose logs --no-color > "$out/compose.log" 2>&1 || true
  ids=$(docker compose ps -q); if [[ -n "$ids" ]]; then docker stats --no-stream $ids > "$out/compose-stats.txt" 2>&1 || true; fi
  if [[ -d tests/target/failsafe-reports ]]; then cp -a tests/target/failsafe-reports/. "$out/"; fi
  if [[ -f tests/target/scenario-results.json ]]; then cp tests/target/scenario-results.json "$out/"; fi
  if [[ -d tests/target/allure-results ]]; then mkdir -p "$out/allure-results";cp -a tests/target/allure-results/. "$out/allure-results/"; fi
  docker compose down --volumes --remove-orphans >> "$out/compose-teardown.log" 2>&1 || status=1
  exit "$status"
}
# Run only this repository's uniquely named lab. No cleanup of other Docker projects.
trap cleanup EXIT
docker compose down --volumes --remove-orphans > "$out/compose-setup.log" 2>&1
docker compose up --build -d --wait --wait-timeout 240 >> "$out/compose-setup.log" 2>&1
mvn -B -ntp -pl tests -am clean verify -Dorderflow.groups="$groups" -Dorderflow.project="$PWD" 2>&1 | tee "$out/maven.log"

if [[ "$profile" = standard || "$profile" = full ]]; then
  mvn -B -ntp -pl contracts/pact -am verify -Ppact-provider 2>&1 | tee "$out/pact-provider.log"
fi
