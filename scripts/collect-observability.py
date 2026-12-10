#!/usr/bin/env python3
"""Collect actual monitoring evidence from the isolated OrderFlow lab."""
import argparse
import base64
import json
import os
from pathlib import Path
import subprocess
import urllib.parse
import urllib.request

def capture(path, url, headers=None):
    request = urllib.request.Request(url, headers=headers or {})
    with urllib.request.urlopen(request, timeout=15) as result:
        payload = json.load(result)
    path.write_text(json.dumps(payload, indent=2, ensure_ascii=False), encoding="utf-8")
    return payload

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("evidence", type=Path)
    args = parser.parse_args()
    directory = args.evidence.resolve()
    directory.mkdir(parents=True, exist_ok=True)
    prom = subprocess.run(["docker", "compose", "exec", "-T", "prometheus",
                           "/bin/promtool", "query", "instant", "http://localhost:9090",
                           "up{job=\"orderflow\"}"], capture_output=True, text=True, timeout=30, check=True)
    (directory / "prometheus-up.txt").write_text(prom.stdout, encoding="utf-8")
    token = base64.b64encode(("admin:" + os.environ["GRAFANA_PASSWORD"]).encode()).decode()
    headers = {"Authorization": "Basic " + token}
    capture(directory / "grafana-health.json", "http://127.0.0.1:13000/api/health", headers)
    dashboards = capture(directory / "grafana-dashboards.json",
                         "http://127.0.0.1:13000/api/search?type=dash-db", headers)
    for dashboard in dashboards:
        uid = dashboard["uid"]
        capture(directory / ("grafana-dashboard-" + uid + ".json"),
                "http://127.0.0.1:13000/api/dashboards/uid/" + urllib.parse.quote(uid, safe=""), headers)
    capture(directory / "jaeger-services.json", "http://127.0.0.1:16686/api/services")
    if len(dashboards) == 0:
        raise SystemExit("Grafana dashboard provisioning missing")
    print("Collected live Prometheus, Grafana and Jaeger evidence")

if __name__ == "__main__":
    main()
