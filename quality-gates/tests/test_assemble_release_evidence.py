"""Synthetic fixtures test the evidence collector, never count as application results."""
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET

GATES = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(GATES))
import assemble_release_evidence as collector


class EvidenceCollectorTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.project = "orderflow-abcdef123456"
        self.commit = "a" * 40

    def write_json(self, path, value):
        collector.dump(self.root / path, value)

    def checkout(self, path="checkout-evidence.json"):
        self.write_json(path, {"commit": self.commit, "clean": True, "github_actions": True,
                               "runner_environment": "github-hosted", "run_id": "1", "job": "full"})

    def test_checkout_rejects_another_revision(self):
        self.checkout()
        self.assertEqual(collector.inspect_checkout(self.root / "checkout-evidence.json",
                                                    self.commit)["commit"], self.commit)
        with self.assertRaises(ValueError):
            collector.inspect_checkout(self.root / "checkout-evidence.json", "b" * 40)

    def test_resources_snapshot(self):
        self.write_json("run-meta.json", {"elapsed_seconds": 12})
        lines = [f"abc {self.project}-{name}-1 0.1% 20MiB / 320MiB 6.25%"
                 for name in sorted(collector.LAB)]
        (self.root / "compose-stats.txt").write_text("\n".join(lines))
        data = collector.inspect_resources(self.root, self.project)
        self.assertEqual(data["total_memory_mib"], len(collector.LAB) * 20)
        self.assertEqual(data["elapsed_seconds"], 12)
        with self.assertRaises(ValueError):
            collector.inspect_resources(self.root, "orderflow-other")

    def test_missing_service_is_rejected(self):
        (self.root / "compose-stats.txt").write_text(
            f"abc {self.project}-order-1 0.1% 20MiB / 320MiB 6.25%")
        with self.assertRaises(ValueError):
            collector.inspect_resources(self.root, self.project)

    def test_pact_report_requires_actual_success(self):
        directory = self.root / "pact-provider"
        directory.mkdir()
        report = directory / "TEST-CatalogProviderIT.xml"
        suite = ET.Element("testsuite", failures="0", errors="0", skipped="0")
        case = ET.SubElement(suite, "testcase", classname="io.orderflow.pact.CatalogProviderIT",
                             name="catalog")
        ET.ElementTree(suite).write(report)
        self.assertEqual(collector.inspect_pact(self.root)[0], 1)
        ET.SubElement(case, "failure")
        ET.ElementTree(suite).write(report)
        with self.assertRaises(ValueError):
            collector.inspect_pact(self.root)

    def test_testcontainers_requires_exact_catalog(self):
        catalog = {("PersistenceIT", f"case{i}"): ("integration", 1) for i in range(25)}
        records = [{"class_name": "example.PersistenceIT", "method_name": f"case{i}", "status": "PASS"}
                   for i in range(25)]
        self.write_json("scenario-results.json", records)
        self.assertEqual(collector.inspect_testcontainers(self.root, catalog), 25)
        records.pop()
        self.write_json("scenario-results.json", records)
        with self.assertRaises(ValueError):
            collector.inspect_testcontainers(self.root, catalog)

    def test_monitoring_requires_real_files_and_all_targets(self):
        (self.root / "allure-report").mkdir()
        (self.root / "allure-report/index.html").write_text("<html>" + "x" * 1001 + "</html>")
        self.write_json("grafana-health.json", {"database": "ok"})
        self.write_json("grafana-dashboards.json", [{"uid": "fixture"}])
        self.write_json("grafana-dashboard-fixture.json", {"dashboard": {"uid": "fixture"}})
        self.write_json("jaeger-services.json", {"data": [x + "-service" for x in collector.BACKENDS]})
        metrics = self.root / "prometheus-up.txt"
        metrics.write_text("\n".join(f'up{{instance="{x}:8080", job="orderflow"}} => 1 @[1]'
                                     for x in collector.BACKENDS))
        collector.inspect_monitoring(self.root)
        metrics.write_text("")
        with self.assertRaises(ValueError):
            collector.inspect_monitoring(self.root)

    def test_dependency_inventory_must_match_sbom(self):
        self.checkout()
        self.write_json("source-review.json", {"commit": self.commit, "status": "PASS",
                        "clean": True, "shallow": False, "revisions_checked": 1, "issues": []})
        self.write_json("bom.json", {"components": [
            {"group": "org.example", "name": "library", "version": "1",
             "purl": "pkg:maven/org.example/library@1"}]})
        report = {"error": None, "missing_license_metadata": [], "checked_at": "fixture",
                  "records": [{"package": "org.example:library", "version": "1",
                               "advisory_status": "NO_MATCH", "advisory_ids": [],
                               "licenses": ["MIT"]}]}
        self.write_json("dependency-inventory.json", report)
        (self.root / "build.log").write_text("BUILD SUCCESS")
        self.assertEqual(collector.inspect_dependencies(self.root, self.commit)["components"], 1)
        report["records"][0]["version"] = "2"
        self.write_json("dependency-inventory.json", report)
        with self.assertRaises(ValueError):
            collector.inspect_dependencies(self.root, self.commit)

    def test_incomplete_runs_never_generate_pass_reviews(self):
        catalog = self.root / "catalog.csv"
        catalog.write_text("test_class,test_method,category,authored_cases\nFixture,case,functional,1\n")
        self.assertEqual(collector.assemble(self.root, catalog, self.commit), 1)
        for name in collector.DERIVED:
            self.assertEqual(collector.load(self.root / name)["status"], "BLOCKED")


if __name__ == "__main__":
    unittest.main()
