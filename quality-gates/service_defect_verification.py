#!/usr/bin/env python3
"""Check that real API/DB tests detect eight fixed business-logic defects in an owned lab.

Each variant is built from a separate disposable Git worktree. No external
system, deployed environment, authentication mechanism or user data is targeted.
A build/startup error, skipped test or infrastructure timeout is never a detection.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import uuid
import xml.etree.ElementTree as ET

import release_gate as gate

ROOT = gate.ROOT
BASE = "services/"
CASES = {
    "quote-total": (
        "order", "OrderQueries", "input.unitPrice(),input.total(),stock.available()",
        "input.unitPrice(),Math.addExact(input.total(),1),stock.available()",
        "OperationalQueriesIT", "F27_quoteIsNonMutatingAndUsesInventory", "functional"),
    "catalog-order": (
        "inventory", "InventoryQueries", "select sku,name from stock order by sku limit",
        "select sku,name from stock order by sku desc limit",
        "OperationalQueriesIT", "F30_catalogPagesHaveStableOrdering", "functional"),
    "stock-summary": (
        "inventory", "InventoryQueries", "coalesce(sum(sold),0) as sold from stock",
        "coalesce(sum(sold),0)+1 as sold from stock",
        "OperationalQueriesIT", "D16_inventorySummaryReconcilesAuthoritativeRows", "data"),
    "refundable-balance": (
        "payment", "PaymentQueries", "long net=Math.subtractExact(p.captured(),p.refunded());",
        "long net=Math.addExact(Math.subtractExact(p.captured(),p.refunded()),1);",
        "OperationalQueriesIT", "D18_refundableBalanceMatchesLedger", "data"),
    "delivery-history": (
        "delivery", "DeliveryService", "select status,created_at from delivery_history where order_id=? order by id",
        "select status,created_at from delivery_history where order_id=? order by id desc",
        "FinancialDataIT", "D09_completedDeliveryHistoryMatchesTerminalState", "data"),
    "order-version": (
        "order", "OrderService", "select event_type,status,version,created_at from order_history",
        "select event_type,status,version+1 as version,created_at from order_history",
        "WorkflowIT", "D04_orderHistoryVersionMonotonic", "data"),
    "notification-type": (
        "notification", "NotificationQueries",
        "select event_id,order_id,correlation_id,event_type,created_at from notifications where event_type=?",
        "select event_id,order_id,correlation_id,'ORDER_STATUS_PAID' as event_type,created_at from notifications where event_type=?",
        "OperationalQueriesIT", "F35_notificationSearchFiltersEventType", "functional"),
    "stock-conservation": (
        "inventory", "InventoryService",
        "if(accepted)updateStock(m.sku(),Inventory.reserve(stocks.getFirst(),m.quantity()));",
        "if(accepted){var held=Inventory.reserve(stocks.getFirst(),m.quantity());"
        "updateStock(m.sku(),new Inventory.Stock(held.available(),held.reserved()+1,held.sold()));}",
        "FinancialDataIT", "D06_reservationAndCancellationConserveStock", "data"),
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def source_path(case):
    service, name, *_ = CASES[case]
    return Path(BASE + service + "-service/src/main/java/io/orderflow/" + service + "/" + name + ".java")


def validate_catalog():
    catalog = gate.read_catalog(ROOT / "docs/test-scenario-catalog.csv")
    require(len(CASES) == 8, "Exactly eight business defects required")
    require(len({(v[4], v[5]) for v in CASES.values()}) == 8, "Duplicate detecting tests")
    for case, (_, _, old, new, cls, method, category) in CASES.items():
        text = (ROOT / source_path(case)).read_text(encoding="utf-8")
        require(text.count(old) == 1 and old != new, f"{case}: mutation anchor not unique")
        require(catalog.get((cls, method)) == (category, 1), f"{case}: incorrect scenario reference")
    return catalog


def run(cmd, cwd, env, log, timeout):
    with log.open("w", encoding="utf-8") as handle:
        return subprocess.run(cmd, cwd=cwd, env=env, stdout=handle,
                              stderr=subprocess.STDOUT, timeout=timeout).returncode


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def evaluate(case, directory, maven_exit):
    *_, cls, method, category = CASES[case]
    rows = json.loads((directory / "scenario-results.json").read_text(encoding="utf-8-sig"))
    require(len(rows) == 1, "Expected exactly one selected integration-test invocation")
    row = rows[0]
    require(gate.method_key(row["class_name"], row["method_name"]) == (cls, method)
            and row["category"] == category and row["status"] == "FAIL",
            "Selected service-level case did not fail")
    testcases = [x for path in directory.glob("TEST-*.xml")
                 for x in ET.parse(path).getroot().findall(".//testcase")]
    matches = [x for x in testcases if gate.method_key(x.get("classname", ""), x.get("name", "")) == (cls, method)]
    require(len(matches) == 1 and type(maven_exit) is int and maven_exit != 0,
            "Missing failed integration assertion")
    failure = matches[0].find("failure")
    require(failure is not None and failure.get("type") == "java.lang.AssertionError",
            "Infrastructure/timeout/configuration error is not a defect detection")
    # Require a business assertion rather than unexpected HTTP/server status or cleanup.
    message = failure.get("message", "")
    require(message and not re.search(r"(?i)expected status code|status code was|cleanup|timed? out", message),
            "Unexpected transport, startup or cleanup failure")
    return {"test": f"{cls}#{method}", "assertion": message[:1200],
            "failure_type": failure.get("type")}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--validate", action="store_true")
    parser.add_argument("--case", choices=CASES)
    parser.add_argument("--baseline", type=Path)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    catalog = validate_catalog()
    if args.validate:
        print("Validated eight isolated business defect definitions and detecting scenarios.")
        return 0
    require(args.case and args.baseline and args.out, "Specify case, baseline and output")
    require(os.getenv("GITHUB_ACTIONS") == "true"
            and os.getenv("RUNNER_ENVIRONMENT") == "github-hosted",
            "Mutant execution is restricted to the repository's disposable hosted runner")
    require(os.getenv("GITHUB_REPOSITORY") ==
            "qa-automation-engineering/OrderFlow-API-Quality-Platform",
            "Not the approved synthetic QA repository")
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    require(os.getenv("GITHUB_SHA") == commit, "Revision mismatch")
    require(not subprocess.check_output(["git", "status", "--porcelain"], cwd=ROOT, text=True).strip(),
            "Dirty checkout")
    issues, _, _ = gate.assess_run(args.baseline.resolve(), catalog, commit)
    require(not issues, "A green full baseline is required before defect verification")
    case = args.case
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    require(not any(out.iterdir()), "Evidence output must be empty")
    report = {"case": case, "commit": commit, "status": "BLOCKED",
              "scope": "business defect in isolated full-service lab"}
    env = dict(os.environ)
    env["COMPOSE_PROJECT_NAME"] = "orderflow-" + uuid.uuid4().hex[:12]
    env["ORDERFLOW_BASE_URL"] = "http://127.0.0.1:8080"
    report["compose_project"] = env["COMPOSE_PROJECT_NAME"]
    credentials = {"POSTGRES_PASSWORD", "DB_ORDER_PASSWORD", "DB_INVENTORY_PASSWORD",
                   "DB_PAYMENT_PASSWORD", "DB_DELIVERY_PASSWORD", "DB_NOTIFICATION_PASSWORD",
                   "DB_READER_PASSWORD", "ALICE_PASSWORD", "BOB_PASSWORD", "OPS_PASSWORD", "GRAFANA_PASSWORD"}
    with tempfile.TemporaryDirectory(prefix="orderflow-service-defect-") as tmp:
        work = Path(tmp) / "checkout"
        added = started = False
        try:
            subprocess.run(["git", "worktree", "add", "--detach", str(work), commit],
                           cwd=ROOT, check=True, capture_output=True, timeout=60)
            added = True
            path = work / source_path(case)
            _, _, old, new, cls, method, category = CASES[case]
            source = path.read_text(encoding="utf-8")
            require(source.count(old) == 1, "Variant anchor changed")
            path.write_text(source.replace(old, new, 1), encoding="utf-8")
            changed = subprocess.check_output(["git", "diff", "--name-only"], cwd=work, text=True).splitlines()
            require(changed == [source_path(case).as_posix()], "Unexpected mutant changes")
            patch = subprocess.check_output(["git", "diff", "--", source_path(case).as_posix()], cwd=work)
            (out / "variant.diff").write_bytes(patch)
            require(run(["bash", "scripts/init-env.sh"], work, env, out / "init.log", 60) == 0,
                    "Synthetic environment setup failed")
            with (out / "init.log").open("a", encoding="utf-8") as log:
                log.write("Synthetic local environment initialized successfully.\n")
            for line in (work / ".env").read_text(encoding="utf-8").splitlines():
                key, value = line.split("=", 1)
                require(key in credentials and re.fullmatch(r"[0-9a-f]{48}", value),
                        "Invalid local fixture credential")
                env[key] = value
            require(all(key in env for key in credentials), "Incomplete fixture credentials")
            started = True
            require(run(["docker", "compose", "up", "--build", "-d", "--wait", "--wait-timeout", "240"],
                        work, env, out / "compose-setup.log", 720) == 0,
                    "Mutant did not build and start; not detected")
            # Force exactly the catalogued existing test. Never edit assertions.
            code = run(["./mvnw", "-B", "-ntp", "-pl", "tests", "-am", "verify",
                        "-Dit.test=" + cls + "#" + method,
                        "-Dorderflow.groups=" + category, "-Dorderflow.project=" + str(work),
                        "-Dfailsafe.failIfNoSpecifiedTests=false"],
                       work, env, out / "maven.log", 600)
            report["maven_exit"] = code
            target = work / "tests/target"
            for f in (target / "failsafe-reports").glob("TEST-*.xml"):
                shutil.copyfile(f, out / f.name)
            if (target / "scenario-results.json").is_file():
                shutil.copyfile(target / "scenario-results.json", out / "scenario-results.json")
            report.update(evaluate(case, out, code))
            report["status"] = "DETECTED"
        except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError, ET.ParseError) as ex:
            report["error"] = str(ex)
        finally:
            if started:
                try:
                    run(["docker", "compose", "logs", "--no-color"], work, env, out / "compose.log", 120)
                    teardown = run(["docker", "compose", "down", "--volumes", "--remove-orphans"],
                                   work, env, out / "compose-teardown.log", 180)
                    report["teardown_exit"] = teardown
                    if teardown != 0:
                        report["status"] = "BLOCKED"
                except (OSError, subprocess.SubprocessError) as ex:
                    report["status"] = "BLOCKED"
                    report["teardown_error"] = str(ex)
            if added:
                removed = subprocess.run(["git", "worktree", "remove", "--force", str(work)],
                                         cwd=ROOT, capture_output=True, timeout=60)
                if removed.returncode != 0:
                    report["status"] = "BLOCKED"
                    report["worktree_cleanup"] = "failed"
    report["sha256"] = {p.name: digest(p) for p in out.iterdir() if p.is_file()}
    (out / "defect-result.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(case, report["status"])
    return int(report["status"] != "DETECTED")


if __name__ == "__main__":
    raise SystemExit(main())
