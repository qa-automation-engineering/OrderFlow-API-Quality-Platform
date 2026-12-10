"""Unit checks for defensive local-lab configuration review."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location(
    "source_review", Path(__file__).resolve().parents[1] / "source_review.py")
source = importlib.util.module_from_spec(spec)
spec.loader.exec_module(source)


class SourceReviewTest(unittest.TestCase):
    def service(self, **changes):
        config = {"mem_limit": "512m", "ports": ["127.0.0.1:8080:8080"],
                  "volumes": ["./config:/app/config:ro", "data:/app/data"],
                  "environment": {"APP_PASSWORD": "${APP_PASSWORD:?required}"}}
        config.update(changes)
        return {"services": {"app": config}, "volumes": {"data": {}}}

    def test_allowed_local_lab(self):
        self.assertEqual(source.review_compose(self.service()), [])

    def test_non_loopback_binding_rejected(self):
        self.assertTrue(source.review_compose(self.service(ports=["8080:8080"])))

    def test_unpinned_image_rejected(self):
        self.assertTrue(source.review_compose(self.service(image="fixture:1")))
        self.assertEqual(source.review_compose(self.service(image="fixture:1@sha256:" + "a" * 64)), [])

    def test_privileged_container_rejected(self):
        self.assertTrue(source.review_compose(self.service(privileged=True)))

    def test_external_mount_rejected(self):
        self.assertTrue(source.review_compose(self.service(volumes=["/outside:/app:ro"])))

    def test_literal_password_rejected(self):
        self.assertTrue(source.review_compose(self.service(environment={"APP_PASSWORD": "fixture"})))

    def test_credential_paths(self):
        self.assertTrue(source.sensitive_path("private/.env"))
        self.assertTrue(source.sensitive_path("private/server.key"))
        self.assertFalse(source.sensitive_path(".env.example"))
        self.assertFalse(source.sensitive_path("README.md"))


if __name__ == "__main__":
    unittest.main()
