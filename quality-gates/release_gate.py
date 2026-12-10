#!/usr/bin/env python3
"""Fail closed on stale, incomplete, duplicate, inconsistent or unverified release evidence."""
from pathlib import Path
import argparse, csv, json, re, collections, hashlib, xml.etree.ElementTree as ET

MIN_CASES={'functional':45,'integration':30,'contract':25,'e2e':20,'async':20,'data':15,'resilience':15,'auth':10}
ROOT=Path(__file__).resolve().parents[1]
REQUIRED_REVIEWS=('service-defect-verification.json','dependency-review.json','clean-clone-verification.json','pact-provider-verification.json','testcontainers-verification.json','resource-measurements.json','release-review.json')

def read_catalog(path):
    expected={}
    with path.open(encoding='utf-8-sig',newline='') as f:
        for row in csv.DictReader(f):
            key=(row['test_class'],row['test_method'])
            if key in expected or row['category'] not in MIN_CASES or int(row['authored_cases'])<1:
                raise ValueError(f'Invalid or duplicate catalog entry: {key}')
            expected[key]=(row['category'],int(row['authored_cases']))
    return expected

def method_key(class_name,name):
    return (class_name.rsplit('.',1)[-1],re.split(r'[\[(]',name,1)[0].strip())

def assess_run(directory,expected,expected_commit=None):
    issues=[];actual_xml=collections.Counter();actual_manifest=collections.Counter();category_counts=collections.Counter()
    commit=None;project=None
    meta=directory/'run-meta.json'
    if not meta.is_file():issues.append('missing fresh run metadata')
    else:
        try:
            m=json.loads(meta.read_text(encoding='utf-8-sig'));commit=m.get('commit');project=m.get('compose_project')
            if not isinstance(commit,str) or not re.fullmatch(r'[0-9a-f]{40}',commit):issues.append('invalid commit')
            if expected_commit and commit!=expected_commit:issues.append('evidence belongs to a different commit')
            if m.get('dirty') is not False or m.get('profile')!='full':issues.append('not a clean full-profile checkout')
            if any(type(m.get(k)) is not int or m[k]!=0 for k in ('maven_exit','pact_exit','exit_code')):issues.append('test, contract or teardown process did not succeed')
            if not isinstance(project,str) or not re.fullmatch(r'orderflow-[0-9a-f]{12}',project):issues.append('invalid isolated Compose project')
            if not isinstance(m.get('elapsed_seconds'),int) or m['elapsed_seconds']<=0:issues.append('invalid elapsed time')
        except (ValueError,TypeError,KeyError) as ex:issues.append(f'invalid run metadata: {ex}')
    xmls=list(directory.glob('TEST-*.xml'))
    if not xmls:issues.append('missing executed Failsafe XML')
    for path in xmls:
        try:
            suite=ET.parse(path).getroot()
            for item in suite.findall('.//testcase'):
                key=method_key(item.get('classname',''),item.get('name',''))
                actual_xml[key]+=1
                if any(item.find(tag) is not None for tag in ('failure','error','skipped')):issues.append(f'JUnit failure/error/skip: {key}')
            if suite.get('errors','0')!='0' or suite.get('failures','0')!='0' or suite.get('skipped','0')!='0':issues.append(f'non-green test suite: {path.name}')
        except (ET.ParseError,ValueError) as ex:issues.append(f'invalid XML {path.name}: {ex}')
    manifest=directory/'scenario-results.json'
    if not manifest.is_file():issues.append('missing scenario/category evidence')
    else:
        try:
            rows=json.loads(manifest.read_text(encoding='utf-8-sig'))
            if not isinstance(rows,list):raise ValueError('manifest is not a list')
            ids=set()
            for row in rows:
                key=method_key(row['class_name'],row['method_name']);identity=row['id'];category=row['category']
                if not identity.startswith(row['class_name']+'#'+row['method_name']) or identity in ids:
                    issues.append(f'invalid or duplicate invocation identity: {identity}');continue
                ids.add(identity);actual_manifest[key]+=1
                if row['status']!='PASS' or key not in expected or expected[key][0]!=category:
                    issues.append(f'non-green or unknown scenario: {identity}');continue
                category_counts[category]+=1
        except (ValueError,KeyError,TypeError,AttributeError) as ex:issues.append(f'invalid scenario manifest: {ex}')
    expected_counts=collections.Counter({key:value[1] for key,value in expected.items()})
    if actual_xml!=expected_counts:issues.append(f'JUnit/catalog mismatch: missing={dict(expected_counts-actual_xml)}, extra={dict(actual_xml-expected_counts)}')
    if actual_manifest!=expected_counts:issues.append(f'manifest/catalog mismatch: missing={dict(expected_counts-actual_manifest)}, extra={dict(actual_manifest-expected_counts)}')
    if actual_xml!=actual_manifest:issues.append('JUnit and invocation manifest disagree')
    for category,minimum in MIN_CASES.items():
        if category_counts[category]<minimum:issues.append(f'{category} {category_counts[category]}/{minimum}')
    for module in ('core','automation-framework'):
        coverage=directory/f'jacoco-{module}.xml'
        if not coverage.is_file():issues.append(f'{module}: measured JaCoCo coverage absent');continue
        try:
            counters={x.attrib['type']:x.attrib for x in ET.parse(coverage).getroot().findall('counter')}
            for kind,threshold in (('LINE',.80),('BRANCH',.70)):
                c=counters[kind];hit,miss=int(c['covered']),int(c['missed'])
                if hit<0 or miss<0 or hit+miss<=0 or hit/(hit+miss)<threshold:
                    issues.append(f'{module}: {kind} coverage below {threshold:.0%}')
        except (ET.ParseError,KeyError,ValueError,ZeroDivisionError) as ex:issues.append(f'{module}: invalid coverage: {ex}')
    for evidence in ('maven.log','pact-provider.log','compose-setup.log','compose-teardown.log','compose-stats.txt'):
        if not (directory/evidence).is_file() or (directory/evidence).stat().st_size==0:issues.append(f'missing process evidence: {evidence}')
    if not list((directory/'allure-results').glob('*-result.json')):issues.append('missing real Allure result artifacts')
    return issues,commit,project

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--evidence',type=Path,default=Path('reports/release'))
    parser.add_argument('--catalog',type=Path,default=ROOT/'docs/test-scenario-catalog.csv')
    parser.add_argument('--expected-commit')
    args=parser.parse_args();root=args.evidence;issues=[];commits=[];projects=[]
    try:expected=read_catalog(args.catalog)
    except (OSError,ValueError,KeyError) as ex:print('BLOCK: catalog:',ex);return 1
    for i in range(1,4):
        problems,commit,project=assess_run(root/f'run-{i}',expected,args.expected_commit)
        issues.extend(f'Full run {i}: {p}' for p in problems)
        commits.append(commit);projects.append(project)
    if None in commits or len(set(commits))!=1:issues.append('three full runs must use the same verified commit')
    if None in projects or len(set(projects))!=3:issues.append('three full runs must use different isolated environments')
    for name in REQUIRED_REVIEWS:
        path=root/name
        if not path.is_file():issues.append(f'Missing evidence: {name}');continue
        try:
            review=json.loads(path.read_text(encoding='utf-8-sig'))
            if review.get('status')!='PASS' or review.get('commit')!=commits[0]:raise ValueError('review not approved for the exact tested commit')
            files=review.get('evidence')
            if not isinstance(files,list) or not files:raise ValueError('review has no attached evidence files')
            hashes=review.get('sha256')
            if not isinstance(hashes,dict) or set(hashes)!=set(files) or len(set(files))!=len(files):raise ValueError('review must include SHA-256 for each unique evidence file')
            for ref in files:
                evidence=(root/ref).resolve()
                if not evidence.is_relative_to(root.resolve()) or not evidence.is_file() or evidence.stat().st_size==0:raise ValueError(f'missing/invalid evidence: {ref}')
                if hashlib.sha256(evidence.read_bytes()).hexdigest()!=hashes[ref]:raise ValueError(f'evidence digest mismatch: {ref}')
        except (ValueError,TypeError,OSError) as ex:issues.append(f'{name}: {ex}')
    for issue in issues:print('BLOCK:',issue)
    print(f'Release gate: {"BLOCKED" if issues else "PASS"} ({len(issues)} blockers)')
    return int(bool(issues))
if __name__=='__main__':raise SystemExit(main())
