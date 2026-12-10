#!/usr/bin/env python3
"""Derive objective release review evidence; never approve missing or failed runs."""
import argparse
import collections
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

import release_gate as gate
import service_defect_verification as defects

BACKENDS = {"order", "inventory", "payment", "delivery", "notification"}
LAB = BACKENDS | {"gateway", "postgres", "kafka", "redis", "payment-provider",
                  "grafana", "prometheus", "jaeger", "notification-provider"}
DERIVED = ("clean-clone-verification.json", "pact-provider-verification.json",
           "testcontainers-verification.json", "resource-measurements.json",
           "dependency-review.json", "service-defect-verification.json")


def load(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def dump(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def checkout(path):
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    clean = not subprocess.check_output(
        ["git", "status", "--porcelain", "--untracked-files=normal"], text=True).strip()
    require(clean, "Checkout is dirty")
    require(os.getenv("GITHUB_SHA") == revision, "Hosted runner SHA mismatch")
    require(os.getenv("GITHUB_ACTIONS") == "true", "Hosted checkout evidence is required")
    require(os.getenv("RUNNER_ENVIRONMENT") == "github-hosted", "Expected hosted ephemeral runner")
    dump(path, {"commit": revision, "clean": clean, "github_actions": True,
                "runner_environment": os.getenv("RUNNER_ENVIRONMENT"),
                "run_id": os.getenv("GITHUB_RUN_ID"), "job": os.getenv("GITHUB_JOB"),
                "attempt": os.getenv("GITHUB_RUN_ATTEMPT")})


def inspect_checkout(path, commit):
    data = load(path)
    require(data.get("commit") == commit and data.get("clean") is True
            and data.get("github_actions") is True
            and data.get("runner_environment") == "github-hosted"
            and bool(data.get("run_id")) and bool(data.get("job")),
            "Missing clean hosted checkout proof")
    return data


def inspect_pact(run):
    files = sorted((run / "pact-provider").glob("TEST-*.xml"))
    require(files, "Pact provider reports missing")
    count = 0
    for path in files:
        suite = ET.parse(path).getroot()
        for case in suite.findall(".//testcase"):
            require(all(case.find(tag) is None for tag in ("failure", "error", "skipped")),
                    "Pact provider verification failed")
            if case.get("classname", "").endswith("CatalogProviderIT"):
                count += 1
        require(all(suite.get(field, "0") == "0" for field in ("failures", "errors", "skipped")),
                "Provider suite is not green")
    require(count > 0, "No actual provider interactions verified")
    return count, files


def inspect_testcontainers(run, catalog):
    expected = collections.Counter({
        key: value[1] for key, value in catalog.items()
        if key[0] in {"PersistenceIT", "TransportStoreIT"}
    })
    require(sum(expected.values()) >= 25, "Incomplete Testcontainers catalog")
    records = load(run / "scenario-results.json")
    actual = collections.Counter(
        gate.method_key(row["class_name"], row["method_name"])
        for row in records if row["status"] == "PASS"
        and row["class_name"].rsplit(".", 1)[-1] in {"PersistenceIT", "TransportStoreIT"})
    require(actual == expected, "Missing or failed PostgreSQL Testcontainers invocations")
    return sum(actual.values())


def memory_mib(number, unit):
    factor = {"B": 1 / 1048576, "KiB": 1 / 1024, "MiB": 1, "GiB": 1024,
              "kB": 1000 / 1048576, "MB": 1000000 / 1048576,
              "GB": 1000000000 / 1048576}
    return float(number) * factor[unit]


def inspect_resources(run, project):
    rows = {}
    pattern = re.compile(
        r"^\S+\s+(\S+)\s+([0-9.]+)%\s+([0-9.]+)([A-Za-z]+)\s*/\s*([0-9.]+)([A-Za-z]+)\s+")
    for line in (run / "compose-stats.txt").read_text(encoding="utf-8-sig").splitlines():
        match = pattern.match(line)
        if not match:
            continue
        name, cpu, memory, unit, limit, limit_unit = match.groups()
        require(name.startswith(project + "-") and name.endswith("-1"),
                "Resource evidence includes a different Compose project")
        service = name[len(project) + 1:-2]
        require(service not in rows, "Duplicate resource measurement")
        rows[service] = {"cpu_percent": float(cpu),
                         "memory_mib": round(memory_mib(memory, unit), 2),
                         "limit_mib": round(memory_mib(limit, limit_unit), 2)}
    require(LAB <= set(rows), "Incomplete service resource measurement")
    require(all(v["memory_mib"] >= 0 and v["limit_mib"] > 0 for v in rows.values()),
            "Invalid resource measurement")
    return {"scope": "end-of-run Docker stats snapshot; not a peak-memory claim",
            "services": rows,
            "total_memory_mib": round(sum(v["memory_mib"] for v in rows.values()), 2),
            "total_cpu_percent": round(sum(v["cpu_percent"] for v in rows.values()), 2),
            "elapsed_seconds": load(run / "run-meta.json")["elapsed_seconds"]}


def inspect_monitoring(run):
    html = run / "allure-report/index.html"
    require(html.is_file() and html.stat().st_size > 1000,
            "Actual generated Allure HTML is missing")
    health = load(run / "grafana-health.json")
    require(health.get("database") == "ok", "Grafana health not confirmed")
    dashboards = load(run / "grafana-dashboards.json")
    require(isinstance(dashboards, list) and dashboards, "Grafana dashboards missing")
    require(all((run / ("grafana-dashboard-" + x["uid"] + ".json")).is_file()
                for x in dashboards), "Provisioned dashboard evidence missing")
    traces = load(run / "jaeger-services.json").get("data", [])
    require(BACKENDS <= {s.removesuffix("-service") for s in traces},
            "Jaeger did not observe all five services")
    metrics = (run / "prometheus-up.txt").read_text(encoding="utf-8-sig")
    for service in BACKENDS:
        require(re.search(r'instance="' + re.escape(service) + r':[^"]+"[^\n]*=>\s*1(?:\s|$)', metrics),
                "Prometheus healthy target missing: " + service)


def inspect_dependencies(directory, commit):
    checkout_data = inspect_checkout(directory / "checkout-evidence.json", commit)
    source = load(directory / "source-review.json")
    require(source.get("commit") == commit and source.get("status") == "PASS"
            and source.get("clean") is True and source.get("shallow") is False
            and source.get("revisions_checked", 0) > 0 and not source.get("issues"),
            "Exact-commit source and history review missing or blocked")
    inventory = load(directory / "dependency-inventory.json")
    bom = load(directory / "bom.json")
    coordinates = {(c["group"] + ":" + c["name"], c["version"]) for c in bom["components"]
                   if c.get("purl", "").startswith("pkg:maven/") and c.get("group") != "io.orderflow"}
    records = inventory["records"]
    observed = {(row["package"], row["version"]) for row in records}
    require(coordinates and observed == coordinates and len(records) == len(coordinates),
            "Advisory report does not cover the exact SBOM")
    require(not inventory.get("error") and not inventory.get("missing_license_metadata"),
            "Incomplete dependency/license review")
    require(all(row.get("advisory_status") == "NO_MATCH" and row.get("licenses")
                and not row.get("advisory_ids") for row in records),
            "Unresolved advisory or license metadata")
    log = (directory / "build.log").read_text(encoding="utf-8-sig")
    require("BUILD SUCCESS" in log and "BUILD FAILURE" not in log,
            "Strict build verification missing")
    return {"components": len(records), "checked_at": inventory["checked_at"],
            "scope": "Maven SBOM, advisory matches and license inventory; not a blanket security claim",
            "checkout": checkout_data}


def inspect_service_defects(directory, commit):
    cases = []
    evidence = []
    projects = set()
    for case in defects.CASES:
        path = directory / ("service-defect-" + case)
        report = load(path / "defect-result.json")
        require(report.get("case") == case and report.get("commit") == commit
                and report.get("status") == "DETECTED" and report.get("teardown_exit") == 0,
                "Missing exact-revision detected defect: " + case)
        project = report.get("compose_project")
        require(isinstance(project, str) and re.fullmatch(r"orderflow-[0-9a-f]{12}", project)
                and project not in projects, "Invalid or reused defect environment")
        projects.add(project)
        hashes = report.get("sha256", {})
        required = {"scenario-results.json", "variant.diff", "maven.log",
                    "compose-setup.log", "compose-teardown.log"}
        require(required <= hashes.keys() and any(n.startswith("TEST-") and n.endswith(".xml")
                                                for n in hashes), "Incomplete mutant artifacts")
        for filename, sha in hashes.items():
            f = path / filename
            require(f.parent == path and f.resolve().is_relative_to(path.resolve())
                    and f.is_file() and digest(f) == sha,
                    "Defect artifact hash mismatch: " + filename)
            # A successful command may write no console output. Preserve and hash it,
            # but an empty optional log cannot be a substantive review evidence file.
            require(filename not in required or f.stat().st_size > 0,
                    "Required defect evidence is empty: " + filename)
            if f.stat().st_size > 0:
                evidence.append(f)
        detail = defects.evaluate(case, path, report["maven_exit"])
        require(detail["test"] == report.get("test"), "Wrong detecting test")
        patch = (path / "variant.diff").read_text(encoding="utf-8")
        _, _, old, new, *_ = defects.CASES[case]
        require(old in patch and new in patch and defects.source_path(case).as_posix() in patch,
                "Defect patch does not match the defined business variant")
        cases.append({"case": case, **detail})
        evidence.append(path / "defect-result.json")
    return cases, evidence


def review(root, name, commit, evidence, detail, error=None):
    files = [p for p in evidence if p.is_file()]
    dump(root / name, {"generator": "assemble_release_evidence", "commit": commit,
                       "status": "BLOCKED" if error else "PASS",
                       "evidence": [p.relative_to(root).as_posix() for p in files],
                       "sha256": {p.relative_to(root).as_posix(): digest(p) for p in files},
                       "detail": detail, "error": error})
    if error:
        print("BLOCK:", name, error)
    return bool(error)


def assemble(root, catalog_path, commit):
    root = root.resolve()
    catalog = gate.read_catalog(catalog_path)
    runs = [root / f"run-{i}" for i in range(1, 4)]
    assessments = [gate.assess_run(run, catalog, commit) for run in runs]
    problems = [f"run-{i}: {issue}" for i, (issues, _, _) in enumerate(assessments, 1)
                for issue in issues]
    projects = [project for _, _, project in assessments]
    if None in projects or len(set(projects)) != 3:
        problems.append("Full runs must use three different Compose projects")
    if problems:
        for name in DERIVED:
            review(root, name, commit, [], {}, "; ".join(problems))
        return 1

    results = []
    checkouts = [run / "checkout-evidence.json" for run in runs]
    try:
        details = [inspect_checkout(path, commit) for path in checkouts]
        results.append(review(root, DERIVED[0], commit, checkouts, details))
    except (OSError, ValueError, KeyError, TypeError) as ex:
        results.append(review(root, DERIVED[0], commit, checkouts, {}, str(ex)))
    try:
        counts, files = [], []
        for run in runs:
            count, paths = inspect_pact(run)
            counts.append(count)
            files.extend(paths)
        results.append(review(root, DERIVED[1], commit, files, counts))
    except (OSError, ValueError, KeyError, TypeError, ET.ParseError) as ex:
        results.append(review(root, DERIVED[1], commit, [], {}, str(ex)))
    try:
        counts = [inspect_testcontainers(run, catalog) for run in runs]
        results.append(review(root, DERIVED[2], commit,
                              [run / "scenario-results.json" for run in runs], counts))
    except (OSError, ValueError, KeyError, TypeError) as ex:
        results.append(review(root, DERIVED[2], commit, [], {}, str(ex)))
    try:
        metrics = [inspect_resources(run, project) for run, project in zip(runs, projects)]
        for run in runs:
            inspect_monitoring(run)
        files = [run / name for run in runs for name in (
            "compose-stats.txt", "run-meta.json", "prometheus-up.txt", "grafana-health.json",
            "grafana-dashboards.json", "jaeger-services.json", "allure-report/index.html")]
        results.append(review(root, DERIVED[3], commit, files, metrics))
    except (OSError, ValueError, KeyError, TypeError) as ex:
        results.append(review(root, DERIVED[3], commit, [], {}, str(ex)))
    quality = root / "quality"
    files = [quality / name for name in ("checkout-evidence.json", "dependency-inventory.json",
                                         "bom.json", "build.log", "source-review.json")]
    try:
        results.append(review(root, DERIVED[4], commit, files,
                              inspect_dependencies(quality, commit)))
    except (OSError, ValueError, KeyError, TypeError) as ex:
        results.append(review(root, DERIVED[4], commit, files, {}, str(ex)))
    try:
        cases, files = inspect_service_defects(root / "defects", commit)
        results.append(review(root, DERIVED[5], commit, files, cases))
    except (OSError, ValueError, KeyError, TypeError, ET.ParseError) as ex:
        results.append(review(root, DERIVED[5], commit, [], {}, str(ex)))
    print("Final engineering review remains a separate acceptance requirement.")
    return int(any(results))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--checkout", type=Path)
    parser.add_argument("--evidence", type=Path)
    parser.add_argument("--catalog", type=Path, default=gate.ROOT / "docs/test-scenario-catalog.csv")
    parser.add_argument("--expected-commit")
    args = parser.parse_args()
    if args.checkout:
        checkout(args.checkout)
        return 0
    if not args.evidence or not args.expected_commit:
        parser.error("--evidence and --expected-commit are required")
    return assemble(args.evidence, args.catalog, args.expected_commit)


if __name__ == "__main__":
    raise SystemExit(main())
