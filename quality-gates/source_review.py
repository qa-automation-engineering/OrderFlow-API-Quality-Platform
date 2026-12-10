#!/usr/bin/env python3
"""Defensive source-history and container configuration review for this local lab."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import yaml

ROOT = Path(__file__).resolve().parents[1]
# Report paths only, never the contents of a potential credential.
SECRET_PATTERNS = [
    r"-----BEGIN ([A-Z0-9 ]+ )?PRIVATE KEY-----",
    r"gh[pousr]_[A-Za-z0-9]{30,}",
    r"github_pat_[A-Za-z0-9_]{40,}",
    r"AKIA[A-Z0-9]{16}",
]


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True, encoding="utf-8")


def sensitive_path(path):
    name = Path(path).name.lower()
    return (name == ".env" or name.startswith(".env.") and name != ".env.example"
            or name in {"id_rsa", "id_ed25519", ".netrc"}
            or name.endswith((".pem", ".key", ".pfx", ".p12")))


def review_compose(document):
    issues = []
    named_volumes = set(document.get("volumes", {}))
    for name, service in document["services"].items():
        if (service.get("privileged") or service.get("network_mode") == "host"
                or service.get("pid") == "host" or service.get("ipc") == "host"
                or service.get("cap_add") or service.get("devices")):
            issues.append(f"{name}: broad host privileges")
        image = service.get("image", "")
        if image and not service.get("build") and not re.search(r"@sha256:[0-9a-f]{64}$", image):
            issues.append(f"{name}: external image digest is not pinned")
        if "mem_limit" not in service:
            issues.append(f"{name}: no memory limit")
        for port in service.get("ports", []):
            if not isinstance(port, str) or not re.fullmatch(r"127\.0\.0\.1:[0-9]+:[0-9]+(?:/tcp)?", port):
                issues.append(f"{name}: non-loopback or unreviewed host binding")
        for volume in service.get("volumes", []):
            if not isinstance(volume, str):
                issues.append(f"{name}: unreviewed volume syntax")
                continue
            parts = volume.split(":")
            if parts[0] in named_volumes:
                continue
            source = parts[0]
            if not source.startswith("./") or ".." in Path(source).parts or parts[-1] != "ro":
                issues.append(f"{name}: bind mount must be repository-local and read-only")
        for key, value in service.get("environment", {}).items():
            if key.endswith("_PASSWORD") and not str(value).startswith("${"):
                issues.append(f"{name}: password setting is not injected")
    return issues


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    commit = git("rev-parse", "HEAD").strip()
    clean = not git("status", "--porcelain", "--untracked-files=normal").strip()
    shallow = git("rev-parse", "--is-shallow-repository").strip() == "true"
    issues = []
    if not clean:
        issues.append("Working tree is not clean")
    if shallow:
        issues.append("History review requires a non-shallow clone")
    revisions = git("rev-list", "--all").splitlines()
    for revision in revisions:
        files = git("ls-tree", "-r", "--name-only", revision).splitlines()
        for path in files:
            if sensitive_path(path):
                issues.append(f"{revision[:8]}: forbidden credential file {path}")
        for pattern in SECRET_PATTERNS:
            result = subprocess.run(["git", "grep", "-I", "-l", "-E", "-e", pattern, revision, "--"],
                                    cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
            if result.returncode not in (0, 1):
                issues.append(f"{revision[:8]}: history scan error")
            elif result.returncode == 0:
                # The scanner itself declares these patterns; its source is not a credential.
                for path in result.stdout.splitlines():
                    if path.split(":", 1)[-1] != "quality-gates/source_review.py":
                        issues.append(f"Potential credential pattern in {path}")
    compose = yaml.safe_load((ROOT / "docker-compose.yml").read_text(encoding="utf-8"))
    issues.extend(review_compose(compose))
    dockerfile = (ROOT / "infrastructure/Dockerfile").read_text(encoding="utf-8")
    if not re.search(r"^USER orderflow\s*$", dockerfile, re.M):
        issues.append("Backend image lacks the expected non-root runtime user")
    for line in dockerfile.splitlines():
        if line.startswith("FROM ") and not re.search(r"@sha256:[0-9a-f]{64}(?:\s|$)", line):
            issues.append("Dockerfile base image digest is not pinned")
    for workflow in (ROOT / ".github/workflows").glob("*.yml"):
        for action in re.findall(r"^\s*-?\s*uses:\s*(\S+)", workflow.read_text(encoding="utf-8"), re.M):
            if not action.startswith("./") and not re.search(r"@[0-9a-f]{40}$", action):
                issues.append(f"{workflow.name}: external action commit is not pinned")
    if not (ROOT / "LICENSE").is_file() or not (ROOT / "LICENSE").stat().st_size:
        issues.append("Project license absent")
    report = {"commit": commit, "status": "BLOCKED" if issues else "PASS",
              "scope": "Tracked Git history, high-confidence credential patterns, local Compose bindings, "
                       "read-only binds, privilege configuration, backend user and project license. "
                       "Not a complete security audit or assurance of absence of secrets.",
              "clean": clean, "shallow": shallow, "revisions_checked": len(revisions),
              "services_checked": len(compose["services"]), "issues": sorted(set(issues))}
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))
    return int(bool(issues))


if __name__ == "__main__":
    raise SystemExit(main())
