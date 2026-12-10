#!/usr/bin/env python3
"""Generate a portable Allure report from actual test result artifacts."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import urllib.request
import zipfile

VERSION = "2.32.0"
SHA256 = "d0670d85cda9677409b1e8615c2a26f5acfbf64658fbb0e05958d70626f99318"
URL = f"https://repo.maven.apache.org/maven2/io/qameta/allure/allure-commandline/{VERSION}/allure-commandline-{VERSION}.zip"
ROOT = Path(__file__).resolve().parents[1]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("evidence", type=Path)
    parser.add_argument("--archive", type=Path)
    args = parser.parse_args()
    evidence = args.evidence.resolve()
    results = evidence / "allure-results"
    if not list(results.glob("*-result.json")):
        raise SystemExit("No executed Allure results; report not generated")
    cache = ROOT / "target" / "allure-cli"
    cache.mkdir(parents=True, exist_ok=True)
    archive = args.archive or (cache / f"allure-{VERSION}.zip")
    if not archive.is_file():
        with urllib.request.urlopen(URL, timeout=60) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != SHA256:
            raise SystemExit("Allure CLI download checksum mismatch")
        archive.write_bytes(data)
    if hashlib.sha256(archive.read_bytes()).hexdigest() != SHA256:
        raise SystemExit("Allure CLI checksum mismatch")
    with zipfile.ZipFile(archive) as source:
        source.extractall(cache)
    executable = cache / f"allure-{VERSION}" / "bin" / ("allure.bat" if os.name == "nt" else "allure")
    if os.name != "nt":
        executable.chmod(0o755)
    output = evidence / "allure-report"
    command = [str(executable), "generate", str(results), "--single-file", "--clean", "-o", str(output)]
    subprocess.run(command, check=True)
    if not (output / "index.html").is_file() or (output / "index.html").stat().st_size == 0:
        raise SystemExit("Allure CLI did not produce HTML")
    print(output / "index.html")

if __name__ == "__main__":
    main()
