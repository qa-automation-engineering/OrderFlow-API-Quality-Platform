#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
for tool in docker java python3 git; do command -v "$tool" >/dev/null || { echo "$tool is required" >&2; exit 1; }; done
profile=${1:-standard}
case "$profile" in
 smoke) groups=smoke;;
 standard) groups=functional,integration,contract,auth;;
 full) groups=functional,integration,contract,e2e,async,data,resilience,auth;;
 reliability) groups=resilience;;
 *) echo 'Usage: scripts/run-lab.sh smoke|standard|full|reliability [report-directory]' >&2; exit 2;;
esac
out=${2:-reports/lab-$profile-$(date -u +%Y%m%dT%H%M%SZ)}
mkdir -p "$out";out=$(realpath "$out")
if [[ -n "$(ls -A "$out")" ]]; then echo "Evidence directory must be empty: $out" >&2; exit 2; fi
# A fresh project identifier prevents cleanup from affecting a previous or unrelated lab.
export COMPOSE_PROJECT_NAME="orderflow-$(python3 -c 'import uuid; print(uuid.uuid4().hex[:12])')"
commit=$(git rev-parse HEAD)
dirty=false; if [[ -n "$(git status --porcelain --untracked-files=normal)" ]]; then dirty=true; fi
./scripts/init-env.sh
while IFS='=' read -r key value; do
  case "$key" in POSTGRES_PASSWORD|DB_ORDER_PASSWORD|DB_INVENTORY_PASSWORD|DB_PAYMENT_PASSWORD|DB_DELIVERY_PASSWORD|DB_NOTIFICATION_PASSWORD|DB_READER_PASSWORD|ALICE_PASSWORD|BOB_PASSWORD|OPS_PASSWORD|GRAFANA_PASSWORD)
    [[ "$value" =~ ^[0-9a-f]{48}$ ]] || { echo "Invalid generated credential for $key" >&2; exit 2; }; export "$key=$value";; esac
done < .env
# Remove only this repository's generated test artifacts before any startup attempt.
rm -rf tests/target/failsafe-reports tests/target/allure-results
rm -f tests/target/scenario-results.json
rm -rf contracts/pact/target/failsafe-reports
maven_exit=not_run
pact_exit=not_run
started=false
start_epoch=$(date +%s)
cleanup(){
  status=$?;trap - EXIT
  docker compose ps > "$out/compose-ps.txt" 2>&1 || true
  docker compose logs --no-color > "$out/compose.log" 2>&1 || true
  ids=$(docker compose ps -q 2>/dev/null || true)
  if [[ -n "$ids" ]]; then docker stats --no-stream $ids > "$out/compose-stats.txt" 2>&1 || true; fi
  if [[ "$started" = true ]]; then
    if [[ -d tests/target/failsafe-reports ]]; then cp -a tests/target/failsafe-reports/. "$out/"; fi
    if [[ -f tests/target/scenario-results.json ]]; then cp tests/target/scenario-results.json "$out/"; fi
    if [[ -d tests/target/allure-results ]]; then mkdir -p "$out/allure-results";cp -a tests/target/allure-results/. "$out/allure-results/"; fi
    if [[ -d "$out/allure-results" ]]; then
      python3 scripts/generate-allure.py "$out" > "$out/allure-generation.log" 2>&1 || status=1
    elif [[ "$maven_exit" = 0 ]]; then
      echo "Executed Allure results missing" > "$out/allure-generation.log"
      status=1
    fi
    python3 scripts/collect-observability.py "$out" > "$out/observability.log" 2>&1 || status=1
    if [[ -d contracts/pact/target/failsafe-reports ]]; then
      mkdir -p "$out/pact-provider"
      cp -a contracts/pact/target/failsafe-reports/. "$out/pact-provider/"
    fi
    for module in core automation-framework; do
      if [[ -f "$module/target/site/jacoco/jacoco.xml" ]]; then cp "$module/target/site/jacoco/jacoco.xml" "$out/jacoco-$module.xml"; fi
    done
  fi
  docker compose down --volumes --remove-orphans >> "$out/compose-teardown.log" 2>&1 || status=1
  python3 - "$out/run-meta.json" "$commit" "$dirty" "$profile" "$maven_exit" "$pact_exit" "$status" "$start_epoch" "$COMPOSE_PROJECT_NAME" <<'PY'
import json,sys,time
path,commit,dirty,profile,maven,pact,status,start,project=sys.argv[1:]
def result(v):return int(v) if v.isdigit() else v
with open(path,'w',encoding='utf-8') as f:
    json.dump(dict(commit=commit,dirty=dirty=='true',profile=profile,maven_exit=result(maven),pact_exit=result(pact),exit_code=int(status),elapsed_seconds=int(time.time())-int(start),compose_project=project),f,indent=2)
PY
  exit "$status"
}
trap cleanup EXIT
docker compose up --build -d --wait --wait-timeout 240 > "$out/compose-setup.log" 2>&1
started=true
# Exercise one real order and its compensation before the full suite. This does not
# replace any required scenario or contribute to the full-profile pass count.
if [[ "$profile" != smoke ]]; then
  mkdir -p "$out/preflight"
  if ./mvnw -B -ntp -pl tests -am clean verify -Dorderflow.groups=smoke -Dorderflow.project="$PWD" 2>&1 | tee "$out/preflight/maven.log"; then preflight_exit=0; else preflight_exit=$?; fi
  if [[ -d tests/target/failsafe-reports ]]; then cp -a tests/target/failsafe-reports/. "$out/preflight/"; fi
  if [[ -f tests/target/scenario-results.json ]]; then cp tests/target/scenario-results.json "$out/preflight/"; fi
  rm -rf tests/target/failsafe-reports tests/target/allure-results
  rm -f tests/target/scenario-results.json
  if [[ "$preflight_exit" != 0 ]]; then exit "$preflight_exit"; fi
fi
if ./mvnw -B -ntp -pl tests -am clean verify -Dorderflow.groups="$groups" -Dorderflow.project="$PWD" 2>&1 | tee "$out/maven.log"; then maven_exit=0; else maven_exit=$?;exit "$maven_exit";fi
if [[ "$profile" = standard || "$profile" = full ]]; then
  if ./mvnw -B -ntp -pl contracts/pact -am verify -Ppact-provider 2>&1 | tee "$out/pact-provider.log"; then pact_exit=0; else pact_exit=$?;exit "$pact_exit";fi
fi
