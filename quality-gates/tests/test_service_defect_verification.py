import json
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import service_defect_verification as defects


class ServiceDefectEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.directory = Path(self.temp.name)
        self.case = "quote-total"
        *_, self.cls, self.method, self.category = defects.CASES[self.case]

    def fixture(self, status="FAIL", kind="java.lang.AssertionError",
                message="Expected 369 but was 370", extra=False):
        rows = [{"class_name": "io.orderflow.tests." + self.cls,
                 "method_name": self.method, "category": self.category, "status": status}]
        if extra:
            rows.append(dict(rows[0]))
        (self.directory / "scenario-results.json").write_text(json.dumps(rows), encoding="utf-8")
        root = ET.Element("testsuite")
        case = ET.SubElement(root, "testcase", classname="io.orderflow.tests." + self.cls,
                             name=self.method)
        ET.SubElement(case, "failure", type=kind, message=message)
        ET.ElementTree(root).write(self.directory / "TEST-TestSuite.xml", encoding="utf-8")

    def test_exact_anchors_and_catalog(self):
        defects.validate_catalog()

    def test_targeted_business_assertion_detected(self):
        self.fixture()
        self.assertEqual(defects.evaluate(self.case, self.directory, 1)["test"],
                         self.cls + "#" + self.method)

    def test_green_build_not_detected(self):
        self.fixture()
        with self.assertRaises(ValueError):
            defects.evaluate(self.case, self.directory, 0)

    def test_skip_not_detected(self):
        self.fixture(status="SKIP")
        with self.assertRaises(ValueError):
            defects.evaluate(self.case, self.directory, 1)

    def test_timeout_not_detected(self):
        self.fixture(kind="java.net.SocketTimeoutException", message="Read timed out")
        with self.assertRaises(ValueError):
            defects.evaluate(self.case, self.directory, 1)

    def test_transport_assertion_not_detected(self):
        self.fixture(message="Expected status code 200 but was 500")
        with self.assertRaises(ValueError):
            defects.evaluate(self.case, self.directory, 1)

    def test_multiple_cases_not_detected(self):
        self.fixture(extra=True)
        with self.assertRaises(ValueError):
            defects.evaluate(self.case, self.directory, 1)


if __name__ == "__main__":
    unittest.main()
