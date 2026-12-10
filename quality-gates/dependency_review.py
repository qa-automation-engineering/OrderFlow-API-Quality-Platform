#!/usr/bin/env python3
"""Inventory licenses and check the exact public Maven package versions in a CycloneDX SBOM.
No repository content or local credentials are sent to the advisory service.
"""
import argparse
import collections
import datetime
import json
from pathlib import Path
import urllib.request

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bom", type=Path)
    parser.add_argument("report", type=Path)
    args = parser.parse_args()
    bom = json.loads(args.bom.read_text(encoding="utf-8-sig"))
    components = [c for c in bom["components"] if c.get("purl", "").startswith("pkg:maven/")
                  and c.get("group") != "io.orderflow"]
    unique = {(c["group"], c["name"], c["version"]): c for c in components}
    records = []
    for (group, name, version), component in sorted(unique.items()):
        licenses = []
        for entry in component.get("licenses", []):
            license = entry.get("license", {})
            licenses.append(license.get("id") or license.get("name") or entry.get("expression") or "UNKNOWN")
        records.append(dict(package=f"{group}:{name}", version=version, licenses=licenses,
                            advisory_ids=[], advisory_status="NOT_CHECKED"))
    error = None
    try:
        for index in range(0, len(records), 40):
            group = records[index:index+40]
            queries = [{"package":{"ecosystem":"Maven","name":r["package"]},"version":r["version"]} for r in group]
            request = urllib.request.Request("https://api.osv.dev/v1/querybatch",
                                            data=json.dumps({"queries":queries}).encode(),
                                            headers={"Content-Type":"application/json"})
            with urllib.request.urlopen(request, timeout=60) as response:
                results = json.load(response)["results"]
            if len(results) != len(group):
                raise ValueError("Incomplete advisory batch")
            for row, result in zip(group, results):
                if result.get("next_page_token"):
                    raise ValueError("Paginated result requires further review")
                row["advisory_ids"] = sorted({v["id"] for v in result.get("vulns",[])})
                row["advisory_status"] = "MATCH" if row["advisory_ids"] else "NO_MATCH"
    except Exception as exc:
        error = str(exc)
    counts = collections.Counter(r["advisory_status"] for r in records)
    unknown = [r["package"] for r in records if not r["licenses"] or "UNKNOWN" in r["licenses"]]
    report = dict(checked_at=datetime.datetime.now(datetime.timezone.utc).isoformat(),
                  scope="Exact public Maven coordinates; no exploit testing. OSV matches require human review.",
                  components=len(records), counts=dict(counts), missing_license_metadata=unknown,
                  license_inventory=dict(collections.Counter(l for r in records for l in r["licenses"])),
                  error=error, records=records)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report,indent=2)+"\n", encoding="utf-8")
    print(json.dumps({k:v for k,v in report.items() if k != "records"},indent=2))
    return int(bool(error or unknown or counts.get("MATCH") or counts.get("NOT_CHECKED")))

if __name__ == "__main__":
    raise SystemExit(main())
