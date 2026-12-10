#!/usr/bin/env python3
import json, pathlib, subprocess, xml.etree.ElementTree as ET, sys
import yaml
ROOT=pathlib.Path(__file__).resolve().parents[1]
files=[p for p in ROOT.rglob('*') if p.is_file() and not any(x in ('.git','.build','target','__pycache__') for x in p.relative_to(ROOT).parts)]
counts={'json':0,'xml':0,'yaml':0,'shell':0}
for p in files:
    if p.suffix=='.json':json.loads(p.read_text());counts['json']+=1
    elif p.suffix=='.xml':ET.parse(p);counts['xml']+=1
    elif p.suffix in ('.yml','.yaml'):yaml.safe_load(p.read_text());counts['yaml']+=1
    elif p.suffix=='.sh':subprocess.run(['bash','-n',str(p)],check=True);counts['shell']+=1
ns={'m':'http://maven.apache.org/POM/4.0.0'}
root=ET.parse(ROOT/'pom.xml');modules=[m.text for m in root.findall('m:modules/m:module',ns)]
for m in modules:
    if not (ROOT/m/'pom.xml').is_file():raise RuntimeError('Missing Maven module '+m)
print('Configuration syntax:',counts,'Maven modules:',len(modules),flush=True)
subprocess.run(['java',str(ROOT/'quality-gates/src/ParseJava.java'),str(ROOT)],check=True)
