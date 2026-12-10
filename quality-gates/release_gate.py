#!/usr/bin/env python3
"""Fail closed: release approval requires actual full-stand reports and measured coverage."""
from pathlib import Path
import argparse,json,xml.etree.ElementTree as ET
MIN_CASES={'functional':45,'integration':30,'contract':25,'e2e':20,'async':20,'data':15,'resilience':15,'auth':10}
def main():
    p=argparse.ArgumentParser();p.add_argument('--evidence',type=Path,default=Path('reports/release'));args=p.parse_args();root=args.evidence
    issues=[]
    for i in range(1,4):
        directory=root/f'run-{i}';xmls=list(directory.glob('TEST-*.xml'))
        if not xmls:issues.append(f'Full run {i}: missing executed TestNG/Failsafe XML');continue
        cases=[]
        for path in xmls:
            suite=ET.parse(path).getroot()
            cases+=suite.findall('.//testcase')
        if len(cases)<180:issues.append(f'Full run {i}: {len(cases)} executed testcases, minimum 180')
        bad=[x.attrib.get('name','?') for x in cases if any(x.find(k) is not None for k in ('failure','error','skipped'))]
        if bad:issues.append(f'Full run {i}: {len(bad)} failures/errors/skips')
        manifest=directory/'scenario-results.json'
        if not manifest.exists():issues.append(f'Full run {i}: missing scenario/category evidence')
        else:
            data=json.loads(manifest.read_text());ids=set();counts={k:0 for k in MIN_CASES}
            for row in data:
                if row.get('id') in ids:issues.append(f'Full run {i}: duplicate scenario ID');continue
                ids.add(row.get('id'))
                if row.get('status')!='PASS' or row.get('category') not in counts:issues.append(f'Full run {i}: invalid scenario result {row.get("id")}');continue
                counts[row['category']]+=1
            for category,minimum in MIN_CASES.items():
                if counts[category]<minimum:issues.append(f'Full run {i}: {category} {counts[category]}/{minimum}')
    for module in ('core','automation-framework'):
        coverage=root/f'jacoco-{module}.xml'
        if not coverage.exists():issues.append(f'{module}: measured JaCoCo coverage absent');continue
        report=ET.parse(coverage).getroot();counters={x.attrib['type']:x.attrib for x in report.findall('counter')}
        for kind,threshold in (('LINE',.80),('BRANCH',.70)):
            c=counters.get(kind)
            if not c:issues.append(f'{module}: {kind} coverage missing');continue
            hit,miss=int(c['covered']),int(c['missed']);ratio=hit/(hit+miss) if hit+miss else 0
            if ratio<threshold:issues.append(f'{module}: {kind} coverage {ratio:.1%} below {threshold:.0%}')
    for filename in ('service-defect-verification.json','dependency-review.json','clean-clone-verification.json','pact-provider-verification.json','testcontainers-verification.json','resource-measurements.json','release-review.json'):
        path=root/filename
        if not path.exists():issues.append(f'Missing evidence: {filename}');continue
        data=json.loads(path.read_text())
        if data.get('status')!='PASS' or not data.get('evidence'):issues.append(f'Not approved: {filename}')
    for issue in issues:print('BLOCK:',issue)
    print(f'Release gate: {"BLOCKED" if issues else "PASS"} ({len(issues)} blockers)')
    return bool(issues)
if __name__=='__main__':raise SystemExit(main())
