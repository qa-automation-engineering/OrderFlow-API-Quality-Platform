import copy
import pathlib
import sys
import unittest
import yaml
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]))
from contract_change_detector import compare_openapi, compare_schema
ROOT=pathlib.Path(__file__).resolve().parents[2]
class CompatibilityTests(unittest.TestCase):
    def setUp(self):
        self.old=yaml.safe_load((ROOT/'contracts/baseline/openapi-v0.1.yaml').read_text());self.new=copy.deepcopy(self.old)
    def test_identical(self):self.assertEqual(compare_openapi(self.old,self.new),[])
    def test_removed_operation(self):del self.new['paths']['/api/orders']['get'];self.assertTrue(compare_openapi(self.old,self.new))
    def test_removed_response(self):del self.new['paths']['/api/orders']['post']['responses']['201'];self.assertTrue(compare_openapi(self.old,self.new))
    def test_changed_role(self):self.new['paths']['/api/orders']['get']['x-role']='OPS';self.assertTrue(compare_openapi(self.old,self.new))
    def test_added_optional_request_field(self):self.new['components']['schemas']['OrderRequest']['properties']['memo']={'type':'string'};self.assertFalse(compare_openapi(self.old,self.new))
    def test_added_required_request_field(self):self.new['components']['schemas']['OrderRequest']['properties']['memo']={'type':'string'};self.new['components']['schemas']['OrderRequest']['required'].append('memo');self.assertTrue(compare_openapi(self.old,self.new))
    def test_removed_response_field(self):del self.new['components']['schemas']['Order']['properties']['owner'];self.new['components']['schemas']['Order']['required'].remove('owner');self.assertTrue(compare_openapi(self.old,self.new))
    def test_narrowed_input(self):self.new['components']['schemas']['OrderRequest']['properties']['quantity']['maximum']=100;self.assertTrue(compare_openapi(self.old,self.new))
    def test_expanded_input(self):self.new['components']['schemas']['OrderRequest']['properties']['quantity']['maximum']=2000;self.assertFalse(compare_openapi(self.old,self.new))
    def test_changed_response_type(self):self.new['components']['schemas']['Order']['properties']['version']['type']='string';self.assertTrue(compare_openapi(self.old,self.new))
    def test_widened_status_enum(self):self.new['components']['schemas']['State']['properties']['status']['enum'].append('OTHER');self.assertTrue(compare_openapi(self.old,self.new))
    def test_removed_required_response(self):self.new['components']['schemas']['Order']['required'].remove('version');self.assertTrue(compare_openapi(self.old,self.new))
    def test_added_optional_response(self):self.new['components']['schemas']['Order']['properties']['tag']={'type':'string'};self.assertFalse(compare_openapi(self.old,self.new))
    def test_schema_version_changed(self):old={'type':'object','properties':{'schemaVersion':{'const':1}}};new={'type':'object','properties':{'schemaVersion':{'const':2}}};issues=[];compare_schema(old,new,old,new,'event','response',issues);self.assertTrue(issues)
if __name__=='__main__':unittest.main()
