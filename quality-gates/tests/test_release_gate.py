"""Synthetic evidence fixtures test the gate itself, not the application."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

spec=importlib.util.spec_from_file_location('release_gate',Path(__file__).resolve().parents[1]/'release_gate.py')
gate=importlib.util.module_from_spec(spec);spec.loader.exec_module(gate)

class ReleaseGateTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.addCleanup(self.temp.cleanup)
        self.root=Path(self.temp.name);self.commit='a'*40
        self.catalog={(f'Test{c}',f'case{i}'): (c,1) for c,n in gate.MIN_CASES.items() for i in range(n)}
        self.rows=[dict(id=f'example.{cls}#{method}',class_name=f'example.{cls}',method_name=method,category=category,status='PASS') for (cls,method),(category,_) in self.catalog.items()]
        self.meta=dict(commit=self.commit,dirty=False,profile='full',maven_exit=0,pact_exit=0,exit_code=0,elapsed_seconds=1,compose_project='orderflow-abcdef123456')
        self.write_json('run-meta.json',self.meta);self.write_json('scenario-results.json',self.rows)
        self.suite=ET.Element('testsuite',errors='0',failures='0',skipped='0')
        for row in self.rows:ET.SubElement(self.suite,'testcase',classname=row['class_name'],name=row['method_name'])
        self.save_xml()
        for module in ('core','automation-framework'):self.coverage(module,85,80)
        for name in ('maven.log','pact-provider.log','compose-setup.log','compose-teardown.log','compose-stats.txt'):(self.root/name).write_text('synthetic gate fixture')
        (self.root/'allure-results').mkdir();self.write_json('allure-results/example-result.json',{})
    def write_json(self,name,data):(self.root/name).write_text(json.dumps(data),encoding='utf-8')
    def save_xml(self):ET.ElementTree(self.suite).write(self.root/'TEST-fixture.xml')
    def coverage(self,module,lines,branches):
        report=ET.Element('report')
        for kind,n in (('LINE',lines),('BRANCH',branches)):ET.SubElement(report,'counter',type=kind,covered=str(n),missed=str(100-n))
        ET.ElementTree(report).write(self.root/f'jacoco-{module}.xml')
    def issues(self,commit=None):return gate.assess_run(self.root,self.catalog,commit or self.commit)[0]
    def test_complete_fixture(self):self.assertEqual(self.issues(),[])
    def test_stale_commit_rejected(self):self.assertTrue(any('different commit' in x for x in self.issues('b'*40)))
    def test_dirty_checkout_rejected(self):
        self.meta['dirty']=True;self.write_json('run-meta.json',self.meta);self.assertTrue(any('clean full-profile' in x for x in self.issues()))
    def test_duplicate_invocation_rejected(self):
        self.rows.append(self.rows[0]);self.write_json('scenario-results.json',self.rows);self.assertTrue(any('duplicate invocation' in x for x in self.issues()))
    def test_missing_xml_case_rejected(self):
        self.suite.remove(self.suite[0]);self.save_xml();self.assertTrue(any('JUnit/catalog mismatch' in x for x in self.issues()))
    def test_failed_case_rejected(self):
        ET.SubElement(self.suite[0],'failure');self.save_xml();self.assertTrue(any('JUnit failure' in x for x in self.issues()))
    def test_wrong_category_rejected(self):
        self.rows[0]['category']='auth';self.write_json('scenario-results.json',self.rows);self.assertTrue(any('non-green or unknown' in x for x in self.issues()))
    def test_low_coverage_rejected(self):
        self.coverage('automation-framework',79,69);self.assertTrue(any('coverage below' in x for x in self.issues()))
    def test_process_failure_rejected(self):
        self.meta['pact_exit']=1;self.write_json('run-meta.json',self.meta);self.assertTrue(any('did not succeed' in x for x in self.issues()))
    def test_missing_allure_rejected(self):
        (self.root/'allure-results/example-result.json').unlink();self.assertTrue(any('missing real Allure' in x for x in self.issues()))
if __name__=='__main__':unittest.main()
